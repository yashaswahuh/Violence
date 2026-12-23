package friends

import (
	"context"
	"crypto/rand"
	"encoding/hex"
	"log"
	"sort"
	"strings"
	"sync"
	"time"
)

// Limits are the ceilings that keep a public server from being filled up or shouted at.
type Limits struct {
	MaxAccounts int
	// MaxRelations is how many people one account may have anything to do with.
	MaxRelations int
	// MaxIncoming is how many unanswered requests may wait for one account.
	MaxIncoming int
}

// DefaultLimits suit a circle of friends with plenty of room.
var DefaultLimits = Limits{MaxAccounts: 5000, MaxRelations: 200, MaxIncoming: 50}

const (
	maxInvites    = 10
	inviteTTL     = 30 * time.Minute
	listeningMin  = time.Minute
	listeningMax  = 10 * time.Minute
	listeningIdle = 5 * time.Minute // when the length of the song is not known
	maxWaiters    = 4

	listeningPerMinute = 30
	requestsPerMinute  = 20
	invitesPerMinute   = 10
)

type listening struct {
	track      Track
	positionMs int64
	at         time.Time
	expires    time.Time
}

type invite struct {
	id      string
	from    string
	code    string
	server  string
	expires time.Time
}

type budgetKey struct {
	id   string
	kind string
}

type budget struct {
	started time.Time
	count   int
}

// Service holds the whole friends graph in memory and writes every change through to its Store.
// Reading never touches the database, so a sleeping free database is only woken by a change.
// What is listened to and invitations are kept in memory alone: no history of either exists.
type Service struct {
	store     Store
	limits    Limits
	now       func() time.Time
	allowance *Allowance

	// writeMu orders changes: whoever holds it may read the maps and rely on them staying put
	// while the store is written. mu guards the maps themselves, and is never held across I/O.
	writeMu sync.Mutex
	mu      sync.Mutex

	ready     bool
	accounts  map[string]Account
	relations map[pair]Relation
	links     map[string]map[string]bool
	listening map[string]listening
	invites   map[string][]invite
	budgets   map[budgetKey]budget

	clock    uint64
	versions map[string]uint64
	changed  map[string]chan struct{}
	waiters  map[string]int
}

// New makes a service over store. It answers nothing until Load has succeeded.
func New(store Store, limits Limits) *Service {
	return &Service{
		store:     store,
		limits:    limits,
		now:       time.Now,
		accounts:  map[string]Account{},
		relations: map[pair]Relation{},
		links:     map[string]map[string]bool{},
		listening: map[string]listening{},
		invites:   map[string][]invite{},
		budgets:   map[budgetKey]budget{},
		// Starts from the clock, so a version a device kept from before a restart is never
		// mistaken for a current one.
		clock:    uint64(time.Now().UnixMilli()),
		versions: map[string]uint64{},
		changed:  map[string]chan struct{}{},
		waiters:  map[string]int{},
	}
}

// Limit makes the service stop answering for the rest of a month once its answers have used
// the allowance. Call before Load.
func (s *Service) Limit(a *Allowance) { s.allowance = a }

// Load reads everything the store holds.
func (s *Service) Load(ctx context.Context) error {
	s.writeMu.Lock()
	defer s.writeMu.Unlock()
	accounts, relations, err := s.store.Load(ctx)
	if err != nil {
		return err
	}
	if err := s.allowance.load(ctx); err != nil {
		return err
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	for _, a := range accounts {
		s.accounts[a.ID] = a
		s.versions[a.ID] = s.clock
	}
	for _, r := range relations {
		_, hasA := s.accounts[r.A]
		_, hasB := s.accounts[r.B]
		if hasA && hasB {
			s.putRelationLocked(r)
		}
	}
	s.ready = true
	return nil
}

// LoadWithRetry keeps trying until the database answers or ctx ends. Jam does not wait for it.
func (s *Service) LoadWithRetry(ctx context.Context) {
	delay := time.Second
	for {
		attempt, cancel := context.WithTimeout(ctx, 30*time.Second)
		err := s.Load(attempt)
		cancel()
		if err == nil {
			log.Print("friends: ready")
			return
		}
		log.Printf("friends: database not ready: %v", err)
		select {
		case <-ctx.Done():
			return
		case <-time.After(delay):
		}
		if delay < time.Minute {
			delay *= 2
		}
	}
}

// Ready reports whether Load has succeeded.
func (s *Service) Ready() bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.ready
}

// Account looks up a registered id.
func (s *Service) Account(id string) (Account, bool) {
	s.mu.Lock()
	defer s.mu.Unlock()
	a, ok := s.accounts[id]
	return a, ok
}

// Register creates the account for id, or returns the one that is already there untouched: a
// device restored from its key must not overwrite the profile it is restoring.
func (s *Service) Register(ctx context.Context, id, name, avatarID, color string) (Account, bool, error) {
	s.writeMu.Lock()
	defer s.writeMu.Unlock()
	if existing, ok := s.Account(id); ok {
		return existing, true, nil
	}
	account, refusal := cleanProfile(id, name, avatarID, color)
	if refusal != nil {
		return Account{}, false, refusal
	}
	s.mu.Lock()
	full := len(s.accounts) >= s.limits.MaxAccounts
	s.mu.Unlock()
	if full {
		return Account{}, false, refuse(503, "server_full", "This server has no room for more accounts.")
	}
	if err := s.store.PutAccount(ctx, account); err != nil {
		return Account{}, false, storeFailed(err)
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	s.accounts[id] = account
	s.bumpLocked(id)
	return account, false, nil
}

// Update changes the profile friends see.
func (s *Service) Update(ctx context.Context, id, name, avatarID, color string) (Account, error) {
	s.writeMu.Lock()
	defer s.writeMu.Unlock()
	old, ok := s.Account(id)
	if !ok {
		return Account{}, noAccount()
	}
	account, refusal := cleanProfile(id, name, avatarID, color)
	if refusal != nil {
		return Account{}, refusal
	}
	if account == old {
		return old, nil
	}
	if err := s.store.PutAccount(ctx, account); err != nil {
		return Account{}, storeFailed(err)
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	s.accounts[id] = account
	s.bumpLocked(id)
	// Everybody who can see this person, in any list.
	for other := range s.links[id] {
		s.bumpLocked(other)
	}
	return account, nil
}

// Delete forgets an account and everything attached to it.
func (s *Service) Delete(ctx context.Context, id string) error {
	s.writeMu.Lock()
	defer s.writeMu.Unlock()
	if _, ok := s.Account(id); !ok {
		return nil
	}
	if err := s.store.DeleteAccount(ctx, id); err != nil {
		return storeFailed(err)
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	for other := range s.links[id] {
		delete(s.relations, pairOf(id, other))
		delete(s.links[other], id)
		s.bumpLocked(other)
	}
	delete(s.links, id)
	delete(s.accounts, id)
	delete(s.listening, id)
	delete(s.invites, id)
	for to, list := range s.invites {
		s.invites[to] = withoutSender(list, id)
	}
	s.bumpLocked(id)
	delete(s.versions, id)
	return nil
}

// Request asks other to be friends with me, and returns the state that leaves things in as I am
// allowed to see it: StatePending or StateAccepted.
func (s *Service) Request(ctx context.Context, me, other string) (string, error) {
	s.writeMu.Lock()
	defer s.writeMu.Unlock()

	s.mu.Lock()
	if !s.spendLocked(me, "request", requestsPerMinute) {
		s.mu.Unlock()
		return "", tooFast()
	}
	if _, ok := s.accounts[me]; !ok {
		s.mu.Unlock()
		return "", noAccount()
	}
	if me == other {
		s.mu.Unlock()
		return "", refuse(422, "is_you", "That is your own profile.")
	}
	if _, ok := s.accounts[other]; !ok {
		s.mu.Unlock()
		return "", refuse(404, "not_online", "They have not turned on online friends yet.")
	}
	rel, exists := s.relations[pairOf(me, other)]
	if !exists {
		if len(s.links[me]) >= s.limits.MaxRelations {
			s.mu.Unlock()
			return "", refuse(409, "friends_full", "Your friends list is full.")
		}
		if s.incomingLocked(other) >= s.limits.MaxIncoming || len(s.links[other]) >= s.limits.MaxRelations {
			s.mu.Unlock()
			return "", refuse(409, "their_list_full", "They cannot receive more requests right now.")
		}
	}
	s.mu.Unlock()

	next := newRelation(me, other, me, StatePending)
	answer := StatePending
	switch {
	case !exists:
	case rel.State == StateAccepted:
		return StateAccepted, nil
	case rel.State == StatePending && rel.Requester == me:
		return StatePending, nil
	case rel.State == StatePending:
		next.State, next.Requester, answer = StateAccepted, other, StateAccepted
	case rel.Requester == me:
		// I was declined. It looks pending to me and rings nobody.
		next = rel
		next.Hidden = false
	case !rel.Hidden:
		// I declined them and have changed my mind, while they are still asking.
		next.State, next.Requester, answer = StateAccepted, other, StateAccepted
	}
	if err := s.save(ctx, next); err != nil {
		return "", err
	}
	return answer, nil
}

// Accept answers other's request.
func (s *Service) Accept(ctx context.Context, me, other string) error {
	s.writeMu.Lock()
	defer s.writeMu.Unlock()
	rel, ok := s.relation(me, other)
	switch {
	case ok && rel.State == StateAccepted:
		return nil
	case ok && rel.State == StatePending && rel.Requester == other:
		rel.State = StateAccepted
		return s.save(ctx, rel)
	}
	return refuse(404, "no_request", "There is no request from them to accept.")
}

// Remove is one gesture for three things: unfriending, declining their request and withdrawing
// mine. Removing what is not there succeeds.
func (s *Service) Remove(ctx context.Context, me, other string) error {
	s.writeMu.Lock()
	defer s.writeMu.Unlock()
	rel, ok := s.relation(me, other)
	if !ok {
		return nil
	}
	switch {
	case rel.State == StatePending && rel.Requester != me:
		rel.State = StateDeclined
		return s.save(ctx, rel)
	case rel.State == StateDeclined && rel.Requester == me:
		rel.Hidden = true
		return s.save(ctx, rel)
	case rel.State == StateDeclined:
		return nil
	}
	if err := s.store.DeleteRelation(ctx, rel.A, rel.B); err != nil {
		return storeFailed(err)
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	delete(s.relations, pairOf(me, other))
	delete(s.links[me], other)
	delete(s.links[other], me)
	s.invites[me] = withoutSender(s.invites[me], other)
	s.invites[other] = withoutSender(s.invites[other], me)
	s.bumpLocked(me)
	s.bumpLocked(other)
	return nil
}

// SetListening records what me is playing for friends to see; a nil track says nothing is.
func (s *Service) SetListening(me string, track *Track, positionMs int64) error {
	var clean Track
	if track != nil {
		t, refusal := cleanTrack(*track)
		if refusal != nil {
			return refusal
		}
		clean = t
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	if _, ok := s.accounts[me]; !ok {
		return noAccount()
	}
	if !s.spendLocked(me, "listening", listeningPerMinute) {
		return tooFast()
	}
	old, had := s.listening[me]
	if had && !old.expires.After(s.now()) {
		had = false
	}
	if track == nil {
		delete(s.listening, me)
		if had {
			s.bumpFriendsLocked(me)
		}
		return nil
	}
	if positionMs < 0 || (clean.DurationMs > 0 && positionMs > clean.DurationMs) {
		positionMs = 0
	}
	life := listeningIdle
	if clean.DurationMs > 0 {
		life = time.Duration(clean.DurationMs-positionMs)*time.Millisecond + listeningMin
		life = min(max(life, listeningMin), listeningMax)
	}
	now := s.now()
	s.listening[me] = listening{track: clean, positionMs: positionMs, at: now, expires: now.Add(life)}
	// A device repeating itself to stay listed is not news.
	if !had || old.track != clean {
		s.bumpFriendsLocked(me)
	}
	return nil
}

// Invite leaves a Jam invitation for a friend.
func (s *Service) Invite(me, other, code, server string) error {
	code, server, refusal := cleanInvite(code, strings.TrimSpace(server))
	if refusal != nil {
		return refusal
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	if !s.spendLocked(me, "invite", invitesPerMinute) {
		return tooFast()
	}
	rel, ok := s.relations[pairOf(me, other)]
	if !ok || rel.State != StateAccepted {
		return refuse(403, "not_friends", "You can only invite a friend.")
	}
	now := s.now()
	// One standing invitation from each friend: the newest.
	list := withoutSender(s.liveInvitesLocked(other, now), me)
	list = append(list, invite{id: randomID(), from: me, code: code, server: server, expires: now.Add(inviteTTL)})
	if len(list) > maxInvites {
		list = list[len(list)-maxInvites:]
	}
	s.invites[other] = list
	s.bumpLocked(other)
	return nil
}

// Dismiss drops an invitation that has been seen.
func (s *Service) Dismiss(me, inviteID string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	list := s.invites[me]
	for i, in := range list {
		if in.id == inviteID {
			s.invites[me] = append(list[:i:i], list[i+1:]...)
			s.bumpLocked(me)
			return
		}
	}
}

// Wait returns what me can see: at once if it has moved on from since, otherwise as soon as it
// does, or after timeout. This is how an invitation arrives promptly without a push service.
func (s *Service) Wait(ctx context.Context, me string, since uint64, timeout time.Duration) (View, error) {
	s.mu.Lock()
	if _, ok := s.accounts[me]; !ok {
		s.mu.Unlock()
		return View{}, noAccount()
	}
	if timeout > 0 && s.versions[me] == since && s.waiters[me] < maxWaiters {
		signal := s.changed[me]
		if signal == nil {
			signal = make(chan struct{})
			s.changed[me] = signal
		}
		s.waiters[me]++
		s.mu.Unlock()
		timer := time.NewTimer(timeout)
		select {
		case <-signal:
		case <-timer.C:
		case <-ctx.Done():
		}
		timer.Stop()
		s.mu.Lock()
		if s.waiters[me]--; s.waiters[me] <= 0 {
			delete(s.waiters, me)
		}
	}
	defer s.mu.Unlock()
	if _, ok := s.accounts[me]; !ok {
		return View{}, noAccount()
	}
	return s.viewLocked(me), nil
}

func (s *Service) viewLocked(me string) View {
	now := s.now()
	view := View{
		Version:  s.versions[me],
		Me:       s.accounts[me],
		Friends:  []FriendView{},
		Incoming: []Account{},
		Outgoing: []Account{},
		Invites:  []InviteView{},
	}
	for other := range s.links[me] {
		rel := s.relations[pairOf(me, other)]
		account := s.accounts[other]
		switch {
		case rel.State == StateAccepted:
			friend := FriendView{Account: account}
			if l, ok := s.listening[other]; ok && l.expires.After(now) {
				friend.Listening = &ListeningView{
					Track:      l.track,
					PositionMs: l.positionMs,
					AgeMs:      now.Sub(l.at).Milliseconds(),
				}
			}
			view.Friends = append(view.Friends, friend)
		case rel.State == StatePending && rel.Requester != me:
			view.Incoming = append(view.Incoming, account)
		case rel.Requester == me && !rel.Hidden:
			view.Outgoing = append(view.Outgoing, account)
		}
	}
	sort.Slice(view.Friends, func(i, j int) bool { return before(view.Friends[i].Account, view.Friends[j].Account) })
	sort.Slice(view.Incoming, func(i, j int) bool { return before(view.Incoming[i], view.Incoming[j]) })
	sort.Slice(view.Outgoing, func(i, j int) bool { return before(view.Outgoing[i], view.Outgoing[j]) })
	for _, in := range s.liveInvitesLocked(me, now) {
		view.Invites = append(view.Invites, InviteView{
			ID:          in.id,
			From:        s.accounts[in.from],
			Code:        in.code,
			Server:      in.server,
			ExpiresInMs: in.expires.Sub(now).Milliseconds(),
		})
	}
	return view
}

func before(a, b Account) bool {
	x, y := strings.ToLower(a.DisplayName), strings.ToLower(b.DisplayName)
	if x != y {
		return x < y
	}
	return a.ID < b.ID
}

func (s *Service) relation(x, y string) (Relation, bool) {
	s.mu.Lock()
	defer s.mu.Unlock()
	r, ok := s.relations[pairOf(x, y)]
	return r, ok
}

// save writes a relation through; the caller holds writeMu.
func (s *Service) save(ctx context.Context, r Relation) error {
	if err := s.store.PutRelation(ctx, r); err != nil {
		return storeFailed(err)
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	s.putRelationLocked(r)
	s.bumpLocked(r.A)
	s.bumpLocked(r.B)
	return nil
}

func (s *Service) putRelationLocked(r Relation) {
	s.relations[pair{r.A, r.B}] = r
	for _, end := range [][2]string{{r.A, r.B}, {r.B, r.A}} {
		if s.links[end[0]] == nil {
			s.links[end[0]] = map[string]bool{}
		}
		s.links[end[0]][end[1]] = true
	}
}

func (s *Service) incomingLocked(id string) int {
	n := 0
	for other := range s.links[id] {
		if r := s.relations[pairOf(id, other)]; r.State == StatePending && r.Requester != id {
			n++
		}
	}
	return n
}

func (s *Service) liveInvitesLocked(id string, now time.Time) []invite {
	live := []invite{}
	for _, in := range s.invites[id] {
		if in.expires.After(now) {
			live = append(live, in)
		}
	}
	s.invites[id] = live
	return live
}

func (s *Service) bumpLocked(id string) {
	s.clock++
	s.versions[id] = s.clock
	if signal := s.changed[id]; signal != nil {
		close(signal)
		delete(s.changed, id)
	}
}

func (s *Service) bumpFriendsLocked(id string) {
	for other := range s.links[id] {
		if s.relations[pairOf(id, other)].State == StateAccepted {
			s.bumpLocked(other)
		}
	}
}

// spendLocked counts one action against an account's allowance for the minute.
func (s *Service) spendLocked(id, kind string, limit int) bool {
	now := s.now()
	key := budgetKey{id, kind}
	b := s.budgets[key]
	if now.Sub(b.started) >= time.Minute {
		b = budget{started: now}
	}
	if b.count >= limit {
		return false
	}
	b.count++
	s.budgets[key] = b
	return true
}

func newRelation(x, y, requester, state string) Relation {
	p := pairOf(x, y)
	return Relation{A: p.a, B: p.b, Requester: requester, State: state}
}

func withoutSender(list []invite, sender string) []invite {
	kept := []invite{}
	for _, in := range list {
		if in.from != sender {
			kept = append(kept, in)
		}
	}
	return kept
}

func randomID() string {
	b := make([]byte, 12)
	_, _ = rand.Read(b) // never fails: crypto/rand aborts the process rather than return an error
	return hex.EncodeToString(b)
}

func noAccount() *Error { return refuse(404, "no_account", "There is no online account for this key.") }

func tooFast() *Error {
	return refuse(429, "rate_limited", "Too many requests. Try again in a minute.")
}

func storeFailed(err error) *Error {
	log.Printf("friends: database write failed: %v", err)
	return refuse(503, "storage_unavailable", "The server could not save that. Try again.")
}
