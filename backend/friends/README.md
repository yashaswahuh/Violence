# Online friends (on hold)

**Not ready for any release or dev build.** The code stays, switched off in both places:

- the app: `FriendsOnline.AVAILABLE` is `false`
  (`app/src/main/java/com/music/violence/data/friends/FriendsOnline.kt`);
- the server: `JAM_FRIENDS_ENABLED` is `false` unless set, and then there is no friends
  API at all, whatever else is set.

Requests, who is whose friend, what a friend is playing, and Jam invitations,
for the apps' Friends screen. Off unless the server is given a database.

### Turning it on

Set `FriendsOnline.AVAILABLE` to `true` in the app, then on the server:

1. Set `JAM_FRIENDS_ENABLED=true`.
2. Make a free Postgres database somewhere that keeps it (for example a Neon
   project). Render's own disk is wiped on every deploy.
3. In the Render dashboard, add the connection string as the environment
   variable `DATABASE_URL`. It is a password: never commit it.
4. On a free host, also set `JAM_FRIENDS_MONTHLY_MB` (see below).
5. Redeploy. The log says `friends: ready`; the tables are made on first start.

For a free server and database that never sleep, see
[SETUP_DB.md](SETUP_DB.md): one Oracle Cloud Always Free machine with
PostgreSQL, this server and Caddy, set up by `backend/deploy/oracle/install.sh`.

Without `DATABASE_URL` the friends API answers `501 friends_disabled` and Jam
works as before. `JAM_FRIENDS_IN_MEMORY=true` offers friends with nothing saved,
for development only.

### Staying free

Render's free plan includes 5 GB of outbound bandwidth a month and suspends
every free service, Jam included, when it runs out. Neon's free plan includes
5 GB of data transfer. Friends are built to stay well inside both:

- A quiet sync waits up to 50 seconds and then answers `204` with no body, so
  an open app costs a few hundred bytes a minute.
- A view of 1 KB or more is gzipped.
- Repeating the same song to stay listed changes nobody's view.
- `JAM_FRIENDS_MONTHLY_MB` caps what friends may send in a calendar month
  (UTC). Past it, every friends call answers `503 resting` until the month
  ends, the apps stop asking for six hours at a time, and Jam carries on. The
  count is kept in the database (`violence_usage`), written every 30 minutes
  and when the host stops the server, so a restart does not reset it. It counts
  friends answers only; leave the rest of the allowance for Jam. With 5 GB,
  `2000` is a reasonable value.
- The server and the free database wake each other rarely: reading never
  touches the database, and the count is written at most twice an hour.

A free Render service sleeps after 15 minutes with no traffic and takes about
a minute to wake. The apps wait up to 130 seconds for an answer, so the first
request after a sleep is slow, not failed. Friends survive a sleep; Jam
parties do not.

### Who is who

No passwords. A phone makes a random key of 26 base32 characters, and the
account's public id is a one-way hash of it (`identity.go`, and
`FriendsKey` in the shared Kotlin module). The key is sent as
`Authorization: Bearer <key>`; nobody can claim an id without its key, and the
database holds no credential at all. The key is also the recovery code.

### What is kept

| | Where |
|---|---|
| Name, avatar id, colour of each account | database |
| Who asked whom, and whether they are friends | database |
| What somebody is playing (only if they switched sharing on) | memory, ten minutes at most |
| Jam invitations | memory, thirty minutes |

No listening history, no photos, no addresses. Deleting an account removes all
of it. Nothing in this folder logs a key, a name, an id or a song.

The whole graph is read into memory at start and written through on change, so
reading never wakes a sleeping database. Like parties, it assumes **one
instance**.

### API

| | |
|---|---|
| `POST /api/friends/register` | `displayName`, `avatarId`, `color`. Makes the account, or returns the existing one unchanged (`existing: true`). Rate limited per IP. |
| `GET /api/friends/sync?since=&wait=` | Everything the account can see: `me`, `friends` (with `listening`), `incoming`, `outgoing`, `invites`, `version`. With `since` equal to the current version the request is held up to `wait` seconds (50 at most) until something changes, then answered `204` with no body if nothing did. |
| `PUT /api/friends/me` | Change the profile. |
| `DELETE /api/friends/me` | Delete the account. |
| `POST /api/friends/requests` | `{"to": id}` → `{"state": "pending" \| "accepted"}`. Asking somebody who is asking you accepts. `404 not_online` for an id with no account. |
| `POST /api/friends/requests/{id}/accept` | |
| `DELETE /api/friends/{id}` | Unfriend, decline, or withdraw. A declined sender is not told, and asking again does not ring. |
| `PUT /api/friends/listening` | `{"track": {videoId?, title, artist?, thumbnailUrl?, durationMs?}, "positionMs"}`, or `{}` for nothing. |
| `POST /api/friends/{id}/invite` | `{"code", "server"?}`: a Jam invitation to a friend. |
| `DELETE /api/friends/invites/{inviteId}` | |

There are no push notifications: an invitation reaches a friend while their app
is open, which is when it holds a sync.

`go test ./friends/` covers the rules; with `FRIENDS_TEST_DATABASE_URL` set to a
**disposable** database it also tests the Postgres store.

### Settings

| Variable | Default | |
|---|---|---|
| `JAM_FRIENDS_ENABLED` | `false` | The server has a friends API only when `true`. |
| `DATABASE_URL` | *(none)* | Postgres connection string. Turns online friends on. Secret. |
| `JAM_FRIENDS_IN_MEMORY` | `false` | Online friends without a database; lost on restart. Development only. |
| `JAM_FRIENDS_MAX_ACCOUNTS` | `5000` | Most online-friends accounts the server will hold. |
| `JAM_FRIENDS_MONTHLY_MB` | `0` (no cap) | Megabytes friends answers may send per calendar month before friends rest until the next. Set it on a free host. |
| `JAM_FRIENDS_REGISTER_RATE_PER_MINUTE` | `5` | New accounts per client IP per minute. |
