package friends

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"strconv"
	"strings"
	"testing"
	"time"
)

const (
	aliceKey = "AAAAAAAAAAAAAAAAAAAAAAAAAA"
	bobKey   = "BBBBBBBBBBBBBBBBBBBBBBBBBB"
	carolKey = "CCCCCCCCCCCCCCCCCCCCCCCCCC"
	// The same pair is asserted by FriendsKeyTest in the shared Kotlin module.
	vectorKey = "0123456789ABCDEFGHJKMNPQRS"
	vectorID  = "be7dead1-1d28-898b-ae1b-ecc92d10c2d6"
)

var (
	alice = IDFromKey(aliceKey)
	bob   = IDFromKey(bobKey)
	carol = IDFromKey(carolKey)
)

func TestKeyAndID(t *testing.T) {
	if got := IDFromKey(vectorKey); got != vectorID {
		t.Fatalf("id of the vector key = %s", got)
	}
	if !idPattern.MatchString(alice) || alice[14] != '8' {
		t.Fatalf("not a version 8 UUID: %s", alice)
	}
	typed, ok := NormalizeKey(" o1234-56789 abcde-fghjk mnpqr-s ")
	if !ok || typed != vectorKey {
		t.Fatalf("a typed key was not read: %q %v", typed, ok)
	}
	for _, bad := range []string{"", "short", vectorKey + "0", strings.Repeat("U", 26), strings.Repeat("!", 26)} {
		if _, ok := NormalizeKey(bad); ok {
			t.Fatalf("accepted %q", bad)
		}
	}
}

func newService(t *testing.T, store Store) *Service {
	t.Helper()
	s := New(store, DefaultLimits)
	if err := s.Load(context.Background()); err != nil {
		t.Fatal(err)
	}
	return s
}

func register(t *testing.T, s *Service, id, name string) {
	t.Helper()
	if _, _, err := s.Register(context.Background(), id, name, "vinyl", "fa2d48"); err != nil {
		t.Fatal(err)
	}
}

func three(t *testing.T) *Service {
	t.Helper()
	s := newService(t, Forgetful{})
	register(t, s, alice, "Alice")
	register(t, s, bob, "Bob")
	register(t, s, carol, "Carol")
	return s
}

func view(t *testing.T, s *Service, id string) View {
	t.Helper()
	v, err := s.Wait(context.Background(), id, 0, 0)
	if err != nil {
		t.Fatal(err)
	}
	return v
}

func names(accounts []Account) string {
	out := []string{}
	for _, a := range accounts {
		out = append(out, a.DisplayName)
	}
	return strings.Join(out, ",")
}

// shape is "friends|incoming|outgoing" by name.
func shape(t *testing.T, s *Service, id string) string {
	t.Helper()
	v := view(t, s, id)
	accounts := []Account{}
	for _, f := range v.Friends {
		accounts = append(accounts, f.Account)
	}
	return names(accounts) + "|" + names(v.Incoming) + "|" + names(v.Outgoing)
}

func want(t *testing.T, s *Service, id, expected string) {
	t.Helper()
	if got := shape(t, s, id); got != expected {
		t.Fatalf("got %q, want %q", got, expected)
	}
}

func ask(t *testing.T, s *Service, from, to, expected string) {
	t.Helper()
	state, err := s.Request(context.Background(), from, to)
	if err != nil || state != expected {
		t.Fatalf("request: state %q err %v, want %q", state, err, expected)
	}
}

func code(err error) string {
	var refusal *Error
	if errors.As(err, &refusal) {
		return refusal.Code
	}
	return ""
}

func TestRequestAcceptAndUnfriend(t *testing.T) {
	s := three(t)
	ctx := context.Background()

	ask(t, s, alice, bob, StatePending)
	ask(t, s, alice, bob, StatePending)
	want(t, s, alice, "||Bob")
	want(t, s, bob, "|Alice|")

	// Only the one asked can accept.
	if got := code(s.Accept(ctx, alice, bob)); got != "no_request" {
		t.Fatalf("the asker accepted: %q", got)
	}
	if err := s.Accept(ctx, bob, alice); err != nil {
		t.Fatal(err)
	}
	want(t, s, alice, "Bob||")
	want(t, s, bob, "Alice||")

	if err := s.Remove(ctx, bob, alice); err != nil {
		t.Fatal(err)
	}
	want(t, s, alice, "||")
	want(t, s, bob, "||")
}

func TestAskingEachOtherMakesFriends(t *testing.T) {
	s := three(t)
	ask(t, s, alice, bob, StatePending)
	ask(t, s, bob, alice, StateAccepted)
	want(t, s, alice, "Bob||")
}

func TestDeclineIsSilentAndAskingAgainRingsNobody(t *testing.T) {
	s := three(t)
	ctx := context.Background()
	ask(t, s, alice, bob, StatePending)
	if err := s.Remove(ctx, bob, alice); err != nil {
		t.Fatal(err)
	}
	want(t, s, alice, "||Bob")
	want(t, s, bob, "||")

	// Withdrawing and asking again changes nothing for Bob.
	if err := s.Remove(ctx, alice, bob); err != nil {
		t.Fatal(err)
	}
	want(t, s, alice, "||")
	ask(t, s, alice, bob, StatePending)
	want(t, s, alice, "||Bob")
	want(t, s, bob, "||")

	// Bob changing his mind while she is still asking makes them friends.
	ask(t, s, bob, alice, StateAccepted)
	want(t, s, bob, "Alice||")
}

func TestAskingAfterTheOtherSideWithdrewStartsAfresh(t *testing.T) {
	s := three(t)
	ctx := context.Background()
	ask(t, s, alice, bob, StatePending)
	_ = s.Remove(ctx, bob, alice)
	_ = s.Remove(ctx, alice, bob)
	ask(t, s, bob, alice, StatePending)
	want(t, s, alice, "|Bob|")
}

func TestRefusals(t *testing.T) {
	s := three(t)
	ctx := context.Background()
	_, err := s.Request(ctx, alice, alice)
	if code(err) != "is_you" {
		t.Fatalf("self: %v", err)
	}
	_, err = s.Request(ctx, alice, IDFromKey(vectorKey))
	if code(err) != "not_online" {
		t.Fatalf("stranger: %v", err)
	}
	if got := code(s.Invite(alice, bob, "ABC123", "")); got != "not_friends" {
		t.Fatalf("invite a stranger: %q", got)
	}
	for _, name := range []string{"", "  ", strings.Repeat("x", 81), "a‮b", "a\nb"} {
		if _, _, err := s.Register(ctx, IDFromKey(vectorKey), name, "vinyl", "fa2d48"); code(err) != "invalid_name" {
			t.Fatalf("name %q: %v", name, err)
		}
	}
}

func TestLimits(t *testing.T) {
	s := New(Forgetful{}, Limits{MaxAccounts: 3, MaxRelations: 5, MaxIncoming: 1})
	if err := s.Load(context.Background()); err != nil {
		t.Fatal(err)
	}
	register(t, s, alice, "Alice")
	register(t, s, bob, "Bob")
	register(t, s, carol, "Carol")
	_, _, err := s.Register(context.Background(), IDFromKey(vectorKey), "Dan", "vinyl", "fa2d48")
	if code(err) != "server_full" {
		t.Fatalf("account cap: %v", err)
	}
	ask(t, s, alice, carol, StatePending)
	_, err = s.Request(context.Background(), bob, carol)
	if code(err) != "their_list_full" {
		t.Fatalf("incoming cap: %v", err)
	}
}

func TestRegisterAgainKeepsTheStoredProfile(t *testing.T) {
	s := three(t)
	account, existing, err := s.Register(context.Background(), alice, "Somebody new", "cat", "000000")
	if err != nil || !existing || account.DisplayName != "Alice" {
		t.Fatalf("restore overwrote the profile: %+v %v %v", account, existing, err)
	}
}

func befriend(t *testing.T, s *Service, x, y string) {
	t.Helper()
	ask(t, s, x, y, StatePending)
	ask(t, s, y, x, StateAccepted)
}

func TestListeningShowsToFriendsAloneAndExpires(t *testing.T) {
	s := three(t)
	now := time.Now()
	s.now = func() time.Time { return now }
	befriend(t, s, alice, bob)

	song := &Track{
		VideoID: "dQw4w9WgXcQ", Title: "Song", Artist: "Band",
		ThumbnailURL: "https://img.example/1.jpg", DurationMs: 200_000,
	}
	before := view(t, s, bob).Version
	stranger := view(t, s, carol).Version
	if err := s.SetListening(alice, song, 50_000); err != nil {
		t.Fatal(err)
	}
	v := view(t, s, bob)
	if v.Version == before || v.Friends[0].Listening == nil || v.Friends[0].Listening.Title != "Song" {
		t.Fatalf("Bob does not see the song: %+v", v)
	}
	if view(t, s, carol).Version != stranger {
		t.Fatal("a stranger was told")
	}
	// Saying the same again is not news.
	same := view(t, s, bob).Version
	_ = s.SetListening(alice, song, 60_000)
	if view(t, s, bob).Version != same {
		t.Fatal("a repeat counted as news")
	}
	// 140s of the song left, and a minute's grace.
	now = now.Add(201 * time.Second)
	if view(t, s, bob).Friends[0].Listening != nil {
		t.Fatal("a finished song is still shown")
	}
	_ = s.SetListening(alice, song, 0)
	_ = s.SetListening(alice, nil, 0)
	if view(t, s, bob).Friends[0].Listening != nil {
		t.Fatal("a stopped song is still shown")
	}
}

func TestLocalSongsCarryNoAddresses(t *testing.T) {
	s := three(t)
	befriend(t, s, alice, bob)
	err := s.SetListening(alice, &Track{
		VideoID: "content://media/1", Title: "Mine", ThumbnailURL: "https://nas.example/cover.jpg",
	}, 0)
	if err != nil {
		t.Fatal(err)
	}
	l := view(t, s, bob).Friends[0].Listening
	if l.VideoID != "" || l.ThumbnailURL != "" {
		t.Fatalf("passed on %q %q", l.VideoID, l.ThumbnailURL)
	}
}

func TestInvites(t *testing.T) {
	s := three(t)
	now := time.Now()
	s.now = func() time.Time { return now }
	befriend(t, s, alice, bob)
	if got := code(s.Invite(alice, bob, "nope", "")); got != "invalid_code" {
		t.Fatalf("bad code: %q", got)
	}
	if got := code(s.Invite(alice, bob, "ABC123", "http://plain.example")); got != "invalid_server" {
		t.Fatalf("plain server: %q", got)
	}
	_ = s.Invite(alice, bob, "abc-123", "")
	if err := s.Invite(alice, bob, "XYZ789", "https://jam.example"); err != nil {
		t.Fatal(err)
	}
	invites := view(t, s, bob).Invites
	if len(invites) != 1 || invites[0].Code != "XYZ789" || invites[0].From.DisplayName != "Alice" {
		t.Fatalf("invites: %+v", invites)
	}
	s.Dismiss(bob, invites[0].ID)
	if len(view(t, s, bob).Invites) != 0 {
		t.Fatal("dismissed invite is still there")
	}
	_ = s.Invite(alice, bob, "XYZ789", "")
	now = now.Add(inviteTTL + time.Second)
	if len(view(t, s, bob).Invites) != 0 {
		t.Fatal("stale invite is still there")
	}
	now = now.Add(time.Minute)
	_ = s.Invite(alice, bob, "XYZ789", "")
	_ = s.Remove(context.Background(), bob, alice)
	if len(view(t, s, bob).Invites) != 0 {
		t.Fatal("an invite outlived the friendship")
	}
}

func TestWaitWakesOnChange(t *testing.T) {
	s := three(t)
	seen := view(t, s, bob).Version
	got := make(chan View, 1)
	go func() {
		v, _ := s.Wait(context.Background(), bob, seen, 5*time.Second)
		got <- v
	}()
	time.Sleep(50 * time.Millisecond)
	ask(t, s, alice, bob, StatePending)
	select {
	case v := <-got:
		if names(v.Incoming) != "Alice" || v.Version == seen {
			t.Fatalf("woke to %+v", v)
		}
	case <-time.After(2 * time.Second):
		t.Fatal("a request did not wake the waiting device")
	}
}

func TestDeleteForgetsEverywhere(t *testing.T) {
	s := three(t)
	befriend(t, s, alice, bob)
	ask(t, s, carol, alice, StatePending)
	_ = s.Invite(alice, bob, "ABC123", "")
	if err := s.Delete(context.Background(), alice); err != nil {
		t.Fatal(err)
	}
	want(t, s, bob, "||")
	want(t, s, carol, "||")
	if len(view(t, s, bob).Invites) != 0 {
		t.Fatal("invite from a deleted account")
	}
	if _, err := s.Wait(context.Background(), alice, 0, 0); code(err) != "no_account" {
		t.Fatalf("deleted account answers: %v", err)
	}
}

type brokenStore struct{ Forgetful }

func (brokenStore) PutRelation(context.Context, Relation) error { return errors.New("disk on fire") }

func TestAFailedWriteChangesNothing(t *testing.T) {
	s := newService(t, brokenStore{})
	register(t, s, alice, "Alice")
	register(t, s, bob, "Bob")
	if _, err := s.Request(context.Background(), alice, bob); code(err) != "storage_unavailable" {
		t.Fatalf("got %v", err)
	}
	want(t, s, bob, "||")
}

func TestHTTP(t *testing.T) {
	s := newService(t, Forgetful{})
	mux := http.NewServeMux()
	allowed := 2
	s.Routes(mux, func(*http.Request) bool { allowed--; return allowed >= 0 })
	server := httptest.NewServer(mux)
	defer server.Close()

	call := func(key, method, path, body string) (int, map[string]any) {
		t.Helper()
		req, _ := http.NewRequest(method, server.URL+path, strings.NewReader(body))
		if key != "" {
			req.Header.Set("Authorization", "Bearer "+key)
		}
		res, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		defer res.Body.Close()
		raw, _ := io.ReadAll(res.Body)
		out := map[string]any{}
		_ = json.Unmarshal(raw, &out)
		return res.StatusCode, out
	}
	expect := func(status int, errorCode string) func(int, map[string]any) map[string]any {
		return func(got int, body map[string]any) map[string]any {
			t.Helper()
			e, _ := body["error"].(string)
			if got != status || e != errorCode {
				t.Fatalf("got %d %q (%v), want %d %q", got, e, body, status, errorCode)
			}
			return body
		}
	}
	profile := func(name string) string {
		return `{"displayName":"` + name + `","avatarId":"vinyl","color":"fa2d48"}`
	}

	expect(401, "unauthorized")(call("", "GET", "/api/friends/sync", ""))
	expect(401, "unauthorized")(call("not-a-key", "GET", "/api/friends/sync", ""))
	expect(404, "no_account")(call(aliceKey, "GET", "/api/friends/sync", ""))

	body := expect(200, "")(call(aliceKey, "POST", "/api/friends/register", profile("Alice")))
	if body["me"].(map[string]any)["id"] != alice {
		t.Fatalf("register: %v", body)
	}
	expect(200, "")(call(bobKey, "POST", "/api/friends/register", profile("Bob")))
	expect(429, "rate_limited")(call(carolKey, "POST", "/api/friends/register", profile("Carol")))
	// Signing back in to an account is not making one.
	expect(200, "")(call(aliceKey, "POST", "/api/friends/register", profile("Alice")))

	expect(422, "invalid_id")(call(aliceKey, "POST", "/api/friends/requests", `{"to":"bob"}`))
	expect(200, "")(call(aliceKey, "POST", "/api/friends/requests", `{"to":"`+bob+`"}`))
	expect(200, "")(call(bobKey, "POST", "/api/friends/requests/"+alice+"/accept", ""))
	expect(200, "")(call(aliceKey, "PUT", "/api/friends/listening", `{"track":{"title":"Song"},"positionMs":0}`))
	expect(200, "")(call(aliceKey, "POST", "/api/friends/"+bob+"/invite", `{"code":"ABC123"}`))
	expect(200, "")(call(aliceKey, "PUT", "/api/friends/me", profile("Alicia")))

	v := expect(200, "")(call(bobKey, "GET", "/api/friends/sync?since=0&wait=0", ""))
	friend := v["friends"].([]any)[0].(map[string]any)
	if friend["displayName"] != "Alicia" || friend["listening"].(map[string]any)["title"] != "Song" {
		t.Fatalf("sync: %v", v)
	}
	invite := v["invites"].([]any)[0].(map[string]any)
	expect(200, "")(call(bobKey, "DELETE", "/api/friends/invites/"+invite["id"].(string), ""))
	expect(200, "")(call(bobKey, "DELETE", "/api/friends/"+alice, ""))
	expect(413, "request_too_large")(call(bobKey, "PUT", "/api/friends/me", profile(strings.Repeat("x", 5000))))
	expect(200, "")(call(aliceKey, "DELETE", "/api/friends/me", ""))
	expect(404, "no_account")(call(aliceKey, "GET", "/api/friends/sync", ""))
}

func TestUnavailable(t *testing.T) {
	mux := http.NewServeMux()
	Unavailable(mux)
	res := httptest.NewRecorder()
	mux.ServeHTTP(res, httptest.NewRequest("GET", "/api/friends/sync", nil))
	if res.Code != 501 || !strings.Contains(res.Body.String(), "friends_disabled") {
		t.Fatalf("%d %s", res.Code, res.Body.String())
	}
}

func TestAQuietSyncIsEmptyAndOutlastsTheServerTimeouts(t *testing.T) {
	s := three(t)
	mux := http.NewServeMux()
	s.Routes(mux, func(*http.Request) bool { return true })
	server := httptest.NewUnstartedServer(mux)
	// Far shorter than the wait asked for, as the real server's are.
	server.Config.ReadTimeout = 500 * time.Millisecond
	server.Config.WriteTimeout = 500 * time.Millisecond
	server.Start()
	defer server.Close()

	sync := func(since string, wait string) (*http.Response, []byte) {
		t.Helper()
		req, _ := http.NewRequest("GET", server.URL+"/api/friends/sync?since="+since+"&wait="+wait, nil)
		req.Header.Set("Authorization", "Bearer "+aliceKey)
		res, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		defer res.Body.Close()
		raw, _ := io.ReadAll(res.Body)
		return res, raw
	}
	res, raw := sync("0", "0")
	var first View
	if res.StatusCode != 200 || json.Unmarshal(raw, &first) != nil {
		t.Fatalf("%d %s", res.StatusCode, raw)
	}
	since := strconv.FormatUint(first.Version, 10)

	started := time.Now()
	res, raw = sync(since, "2")
	if res.StatusCode != http.StatusNoContent || len(raw) != 0 {
		t.Fatalf("unchanged: %d %q", res.StatusCode, raw)
	}
	if waited := time.Since(started); waited < 1900*time.Millisecond {
		t.Fatalf("answered after %v, before the wait was over", waited)
	}

	go func() {
		time.Sleep(700 * time.Millisecond)
		_, _ = s.Request(context.Background(), bob, alice)
	}()
	res, raw = sync(since, "2")
	var next View
	if res.StatusCode != 200 || json.Unmarshal(raw, &next) != nil || len(next.Incoming) != 1 {
		t.Fatalf("changed: %d %s", res.StatusCode, raw)
	}
}

func TestABigViewIsCompressed(t *testing.T) {
	s := newService(t, Forgetful{})
	register(t, s, alice, "Alice")
	for i := range 12 {
		key := fmt.Sprintf("%026d", i)
		register(t, s, IDFromKey(key), fmt.Sprintf("Friend with a long name %d", i))
		if _, err := s.Request(context.Background(), IDFromKey(key), alice); err != nil {
			t.Fatal(err)
		}
	}
	mux := http.NewServeMux()
	s.Routes(mux, func(*http.Request) bool { return true })
	server := httptest.NewServer(mux)
	defer server.Close()

	req, _ := http.NewRequest("GET", server.URL+"/api/friends/sync?since=0&wait=0", nil)
	req.Header.Set("Authorization", "Bearer "+aliceKey)
	res, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	var view View
	if err := json.NewDecoder(res.Body).Decode(&view); err != nil || !res.Uncompressed || len(view.Incoming) != 12 {
		t.Fatalf("compressed %v, %d requests, %v", res.Uncompressed, len(view.Incoming), err)
	}
}

type countingStore struct {
	Forgetful
	usage map[string]int64
}

func (c *countingStore) Usage(_ context.Context, month string) (int64, error) {
	return c.usage[month], nil
}

func (c *countingStore) AddUsage(_ context.Context, month string, bytes int64) error {
	c.usage[month] += bytes
	return nil
}

func TestTheMonthlyAllowance(t *testing.T) {
	store := &countingStore{usage: map[string]int64{"2026-12": 900}}
	now := time.Date(2026, 12, 31, 23, 0, 0, 0, time.UTC)
	allowance := NewAllowance(store, 2000)
	allowance.now = func() time.Time { return now }
	s := New(store, DefaultLimits)
	s.Limit(allowance)
	if err := s.Load(context.Background()); err != nil {
		t.Fatal(err)
	}
	mux := http.NewServeMux()
	s.Routes(mux, func(*http.Request) bool { return true })
	call := func() *httptest.ResponseRecorder {
		res := httptest.NewRecorder()
		req := httptest.NewRequest("POST", "/api/friends/register", strings.NewReader(`{"displayName":"Alice","avatarId":"vinyl","color":"fa2d48"}`))
		req.Header.Set("Authorization", "Bearer "+aliceKey)
		mux.ServeHTTP(res, req)
		return res
	}

	for range 3 {
		if res := call(); res.Code != 200 {
			t.Fatalf("within the allowance: %d %s", res.Code, res.Body.String())
		}
	}
	if res := call(); res.Code != 503 || !strings.Contains(res.Body.String(), "resting") {
		t.Fatalf("over the allowance: %d %s", res.Code, res.Body.String())
	}
	allowance.Save(context.Background())
	if store.usage["2026-12"] <= 2000 {
		t.Fatalf("saved %d", store.usage["2026-12"])
	}

	// A restart remembers the month; the next month starts afresh.
	again := NewAllowance(store, 2000)
	again.now = allowance.now
	if err := again.load(context.Background()); err != nil || !again.Spent() {
		t.Fatalf("after a restart: spent %v, %v", again.Spent(), err)
	}
	now = now.Add(2 * time.Hour)
	if allowance.Spent() || call().Code != 200 {
		t.Fatal("still resting in a new month")
	}
}
