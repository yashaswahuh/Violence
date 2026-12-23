package friends

import (
	"net/url"
	"regexp"
	"strings"
	"unicode"
	"unicode/utf8"

	"github.com/yashaswahuh/Violence/backend/codes"
)

// Account is everything kept about a person: what their profile card already says.
type Account struct {
	ID          string `json:"id"`
	DisplayName string `json:"displayName"`
	AvatarID    string `json:"avatarId"`
	Color       string `json:"color"`
}

// The states a Relation can be in.
const (
	StatePending  = "pending"
	StateAccepted = "accepted"
	// StateDeclined remembers a refused request, so asking again does not ring the other
	// person a second time. The one who asked is not told.
	StateDeclined = "declined"
)

// Relation is the one record there is about two people. A sorts before B.
type Relation struct {
	A, B      string
	Requester string
	State     string
	// Hidden marks a declined request its sender has since withdrawn from their own list.
	Hidden bool
}

type pair struct{ a, b string }

func pairOf(x, y string) pair {
	if x < y {
		return pair{x, y}
	}
	return pair{y, x}
}

// Track is the song a friend says they are listening to.
type Track struct {
	VideoID      string `json:"videoId,omitempty"`
	Title        string `json:"title"`
	Artist       string `json:"artist,omitempty"`
	ThumbnailURL string `json:"thumbnailUrl,omitempty"`
	DurationMs   int64  `json:"durationMs,omitempty"`
}

// ListeningView is a friend's current song, PositionMs into it AgeMs ago.
type ListeningView struct {
	Track
	PositionMs int64 `json:"positionMs"`
	AgeMs      int64 `json:"ageMs"`
}

type FriendView struct {
	Account
	Listening *ListeningView `json:"listening,omitempty"`
}

type InviteView struct {
	ID          string  `json:"id"`
	From        Account `json:"from"`
	Code        string  `json:"code"`
	Server      string  `json:"server,omitempty"`
	ExpiresInMs int64   `json:"expiresInMs"`
}

// View is everything one person is shown, sent whole each time: the lists are small, and a whole
// picture cannot drift the way a stream of changes can.
type View struct {
	Version  uint64       `json:"version"`
	Me       Account      `json:"me"`
	Friends  []FriendView `json:"friends"`
	Incoming []Account    `json:"incoming"`
	Outgoing []Account    `json:"outgoing"`
	Invites  []InviteView `json:"invites"`
}

// Error is a refusal with a status and a code the apps can act on.
type Error struct {
	Status  int
	Code    string
	Message string
}

func (e *Error) Error() string { return e.Message }

func refuse(status int, code, message string) *Error {
	return &Error{Status: status, Code: code, Message: message}
}

const (
	maxNameBytes   = 80
	maxTextBytes   = 200
	maxURLBytes    = 500
	maxServerBytes = 300
	maxDurationMs  = 24 * 60 * 60 * 1000
)

var (
	idPattern      = regexp.MustCompile(`^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$`)
	avatarPattern  = regexp.MustCompile(`^[a-z0-9]{1,16}$`)
	colorPattern   = regexp.MustCompile(`^[0-9a-f]{6}$`)
	videoIDPattern = regexp.MustCompile(`^[A-Za-z0-9_-]{11}$`)
)

// cleanText trims value and accepts it if it is valid UTF-8 of 1..max bytes with nothing in it
// that renders as a control or a change of direction.
func cleanText(value string, max int) (string, bool) {
	v := strings.TrimSpace(value)
	if v == "" || len(v) > max || !utf8.ValidString(v) {
		return "", false
	}
	for _, r := range v {
		if unicode.IsControl(r) || (r >= 0x202A && r <= 0x202E) || (r >= 0x2066 && r <= 0x2069) {
			return "", false
		}
	}
	return v, true
}

func cleanProfile(id, name, avatarID, color string) (Account, *Error) {
	clean, ok := cleanText(name, maxNameBytes)
	if !ok {
		return Account{}, refuse(422, "invalid_name", "That name cannot be used.")
	}
	avatarID = strings.ToLower(strings.TrimSpace(avatarID))
	if !avatarPattern.MatchString(avatarID) {
		return Account{}, refuse(422, "invalid_avatar", "That avatar cannot be used.")
	}
	color = strings.ToLower(strings.TrimSpace(color))
	if !colorPattern.MatchString(color) {
		return Account{}, refuse(422, "invalid_color", "That colour cannot be used.")
	}
	return Account{ID: id, DisplayName: clean, AvatarID: avatarID, Color: color}, nil
}

func httpsURL(raw string, max int) (string, bool) {
	if len(raw) > max {
		return "", false
	}
	u, err := url.Parse(raw)
	if err != nil || u.Scheme != "https" || u.Host == "" || u.User != nil {
		return "", false
	}
	return u.String(), true
}

// cleanTrack keeps what can be shown. A video id or a picture that is not what it should be is
// dropped rather than passed on: local and home-server songs have neither.
func cleanTrack(t Track) (Track, *Error) {
	title, ok := cleanText(t.Title, maxTextBytes)
	if !ok {
		return Track{}, refuse(422, "invalid_track", "A track needs a title.")
	}
	out := Track{Title: title}
	if artist, ok := cleanText(t.Artist, maxTextBytes); ok {
		out.Artist = artist
	}
	if videoIDPattern.MatchString(t.VideoID) {
		out.VideoID = t.VideoID
		if thumbnail, ok := httpsURL(t.ThumbnailURL, maxURLBytes); ok {
			out.ThumbnailURL = thumbnail
		}
	}
	if t.DurationMs > 0 && t.DurationMs <= maxDurationMs {
		out.DurationMs = t.DurationMs
	}
	return out, nil
}

func cleanInvite(code, server string) (string, string, *Error) {
	code = codes.Normalise(code)
	if !codes.IsValid(code) {
		return "", "", refuse(422, "invalid_code", "That is not a Jam code.")
	}
	if server == "" {
		return code, "", nil
	}
	clean, ok := httpsURL(server, maxServerBytes)
	if !ok {
		return "", "", refuse(422, "invalid_server", "A Jam server address must be https.")
	}
	return code, clean, nil
}
