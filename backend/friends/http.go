package friends

import (
	"bytes"
	"compress/gzip"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"strconv"
	"strings"
	"time"
)

const (
	maxBodyBytes = 4 * 1024
	// MaxWait is the longest a sync is held open. A free host counts every byte it sends, and
	// every answer costs its headers, so the longer a quiet sync waits the cheaper friends are.
	MaxWait = 50 * time.Second
	// gzipFrom is the size from which a view is worth compressing.
	gzipFrom = 1024
)

type profileBody struct {
	DisplayName string `json:"displayName"`
	AvatarID    string `json:"avatarId"`
	Color       string `json:"color"`
}

// Routes adds the friends API to mux. allowRegister limits how fast one caller can make accounts.
//
// Nothing here logs a key, a name, an id or a song.
func (s *Service) Routes(mux *http.ServeMux, allowRegister func(*http.Request) bool) {
	mux.HandleFunc("POST /api/friends/register", s.handle(false, func(w http.ResponseWriter, r *http.Request, me string) error {
		if _, known := s.Account(me); !known && !allowRegister(r) {
			return refuse(429, "rate_limited", "Too many new accounts from this address. Try again in a minute.")
		}
		var body profileBody
		if err := readBody(w, r, &body); err != nil {
			return err
		}
		account, existing, err := s.Register(r.Context(), me, body.DisplayName, body.AvatarID, body.Color)
		if err != nil {
			return err
		}
		reply(w, http.StatusOK, map[string]any{"me": account, "existing": existing})
		return nil
	}))

	mux.HandleFunc("GET /api/friends/sync", s.handle(true, func(w http.ResponseWriter, r *http.Request, me string) error {
		since, _ := strconv.ParseUint(r.URL.Query().Get("since"), 10, 64)
		seconds, _ := strconv.Atoi(r.URL.Query().Get("wait"))
		wait := min(max(time.Duration(seconds)*time.Second, 0), MaxWait)
		// The server's own timeouts suit quick requests; a held sync needs longer. Without the
		// read deadline the request would be cancelled when the server stops reading.
		deadline := time.Now().Add(wait + 10*time.Second)
		control := http.NewResponseController(w)
		_ = control.SetReadDeadline(deadline)
		_ = control.SetWriteDeadline(deadline)
		view, err := s.Wait(r.Context(), me, since, wait)
		if err != nil {
			return err
		}
		if since != 0 && view.Version == since {
			// Nothing changed: an empty answer instead of the same view again.
			w.WriteHeader(http.StatusNoContent)
			return nil
		}
		replyCompressed(w, r, http.StatusOK, view)
		return nil
	}))

	mux.HandleFunc("PUT /api/friends/me", s.handle(true, func(w http.ResponseWriter, r *http.Request, me string) error {
		var body profileBody
		if err := readBody(w, r, &body); err != nil {
			return err
		}
		account, err := s.Update(r.Context(), me, body.DisplayName, body.AvatarID, body.Color)
		if err != nil {
			return err
		}
		reply(w, http.StatusOK, map[string]any{"me": account})
		return nil
	}))

	mux.HandleFunc("DELETE /api/friends/me", s.handle(false, func(w http.ResponseWriter, r *http.Request, me string) error {
		if err := s.Delete(r.Context(), me); err != nil {
			return err
		}
		ok(w)
		return nil
	}))

	mux.HandleFunc("POST /api/friends/requests", s.handle(true, func(w http.ResponseWriter, r *http.Request, me string) error {
		var body struct {
			To string `json:"to"`
		}
		if err := readBody(w, r, &body); err != nil {
			return err
		}
		other, err := parseID(body.To)
		if err != nil {
			return err
		}
		state, failed := s.Request(r.Context(), me, other)
		if failed != nil {
			return failed
		}
		reply(w, http.StatusOK, map[string]string{"state": state})
		return nil
	}))

	mux.HandleFunc("POST /api/friends/requests/{id}/accept", s.handle(true, func(w http.ResponseWriter, r *http.Request, me string) error {
		other, err := parseID(r.PathValue("id"))
		if err != nil {
			return err
		}
		if failed := s.Accept(r.Context(), me, other); failed != nil {
			return failed
		}
		ok(w)
		return nil
	}))

	mux.HandleFunc("DELETE /api/friends/{id}", s.handle(true, func(w http.ResponseWriter, r *http.Request, me string) error {
		other, err := parseID(r.PathValue("id"))
		if err != nil {
			return err
		}
		if failed := s.Remove(r.Context(), me, other); failed != nil {
			return failed
		}
		ok(w)
		return nil
	}))

	mux.HandleFunc("PUT /api/friends/listening", s.handle(true, func(w http.ResponseWriter, r *http.Request, me string) error {
		var body struct {
			Track      *Track `json:"track"`
			PositionMs int64  `json:"positionMs"`
		}
		if err := readBody(w, r, &body); err != nil {
			return err
		}
		if err := s.SetListening(me, body.Track, body.PositionMs); err != nil {
			return err
		}
		ok(w)
		return nil
	}))

	mux.HandleFunc("POST /api/friends/{id}/invite", s.handle(true, func(w http.ResponseWriter, r *http.Request, me string) error {
		other, err := parseID(r.PathValue("id"))
		if err != nil {
			return err
		}
		var body struct {
			Code   string `json:"code"`
			Server string `json:"server"`
		}
		if err := readBody(w, r, &body); err != nil {
			return err
		}
		if failed := s.Invite(me, other, body.Code, body.Server); failed != nil {
			return failed
		}
		ok(w)
		return nil
	}))

	mux.HandleFunc("DELETE /api/friends/invites/{inviteId}", s.handle(true, func(w http.ResponseWriter, r *http.Request, me string) error {
		s.Dismiss(me, r.PathValue("inviteId"))
		ok(w)
		return nil
	}))
}

// Unavailable answers the friends API on a server that has no database configured.
func Unavailable(mux *http.ServeMux) {
	mux.HandleFunc("/api/friends/", func(w http.ResponseWriter, r *http.Request) {
		reply(w, http.StatusNotImplemented, map[string]string{
			"error":   "friends_disabled",
			"message": "This server does not offer online friends.",
		})
	})
}

type handler func(w http.ResponseWriter, r *http.Request, me string) error

// handle reads who is calling from their key and turns a refusal into a response. With
// registered, a key without an account is refused before the handler runs.
func (s *Service) handle(registered bool, next handler) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		counted := &countingWriter{ResponseWriter: w}
		defer func() { s.allowance.Add(counted.bytes + headerBytes) }()
		w = counted
		w.Header().Set("Cache-Control", "no-store")
		err := func() error {
			if s.allowance.Spent() {
				return refuse(503, "resting", "Online friends are resting until next month.")
			}
			if !s.Ready() {
				return refuse(503, "starting", "Friends are still starting up. Try again shortly.")
			}
			scheme, value, found := strings.Cut(r.Header.Get("Authorization"), " ")
			key, valid := NormalizeKey(value)
			if !found || !strings.EqualFold(scheme, "Bearer") || !valid {
				return refuse(401, "unauthorized", "Missing or malformed key.")
			}
			me := IDFromKey(key)
			if registered {
				if _, ok := s.Account(me); !ok {
					return noAccount()
				}
			}
			return next(w, r, me)
		}()
		if err == nil {
			return
		}
		var refusal *Error
		if !errors.As(err, &refusal) {
			refusal = refuse(500, "server_error", "Something went wrong.")
		}
		reply(w, refusal.Status, map[string]string{"error": refusal.Code, "message": refusal.Message})
	}
}

func parseID(raw string) (string, error) {
	id := strings.ToLower(strings.TrimSpace(raw))
	if !idPattern.MatchString(id) {
		return "", refuse(422, "invalid_id", "That is not a profile id.")
	}
	return id, nil
}

func readBody(w http.ResponseWriter, r *http.Request, into any) error {
	decoder := json.NewDecoder(http.MaxBytesReader(w, r.Body, maxBodyBytes))
	if err := decoder.Decode(into); err != nil {
		var tooBig *http.MaxBytesError
		if errors.As(err, &tooBig) {
			return refuse(413, "request_too_large", "Request body is too large.")
		}
		return refuse(422, "invalid_json", "Malformed JSON body.")
	}
	if err := decoder.Decode(&struct{}{}); err != io.EOF {
		return refuse(422, "invalid_json", "Request body must contain one JSON object.")
	}
	return nil
}

func reply(w http.ResponseWriter, status int, body any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(body)
}

// replyCompressed is reply, gzipped when that is worth it and the caller can read it.
func replyCompressed(w http.ResponseWriter, r *http.Request, status int, body any) {
	data, err := json.Marshal(body)
	if err != nil {
		reply(w, http.StatusInternalServerError, map[string]string{"error": "server_error", "message": "Something went wrong."})
		return
	}
	w.Header().Set("Content-Type", "application/json")
	if len(data) >= gzipFrom && acceptsGzip(r) {
		var packed bytes.Buffer
		zw := gzip.NewWriter(&packed)
		_, _ = zw.Write(data)
		if zw.Close() == nil {
			w.Header().Set("Content-Encoding", "gzip")
			w.Header().Set("Vary", "Accept-Encoding")
			data = packed.Bytes()
		}
	}
	w.WriteHeader(status)
	_, _ = w.Write(data)
}

func acceptsGzip(r *http.Request) bool {
	for _, part := range strings.Split(r.Header.Get("Accept-Encoding"), ",") {
		name, params, _ := strings.Cut(strings.TrimSpace(part), ";")
		if strings.EqualFold(strings.TrimSpace(name), "gzip") {
			weight, given := strings.CutPrefix(strings.TrimSpace(params), "q=")
			if !given {
				return true
			}
			q, err := strconv.ParseFloat(weight, 64)
			return err == nil && q > 0
		}
	}
	return false
}

func ok(w http.ResponseWriter) { reply(w, http.StatusOK, map[string]bool{"ok": true}) }

// countingWriter counts the bytes of an answer for the Allowance.
type countingWriter struct {
	http.ResponseWriter
	bytes int64
}

func (c *countingWriter) Write(p []byte) (int, error) {
	n, err := c.ResponseWriter.Write(p)
	c.bytes += int64(n)
	return n, err
}

// Unwrap lets http.ResponseController reach the connection.
func (c *countingWriter) Unwrap() http.ResponseWriter { return c.ResponseWriter }
