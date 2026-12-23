package config

import (
	"log"
	"net/url"
	"os"
	"strconv"
	"strings"
)

func getInt(key string, fallback int) int {
	val := os.Getenv(key)
	if val == "" {
		return fallback
	}
	parsed, err := strconv.Atoi(strings.TrimSpace(val))
	if err != nil {
		return fallback
	}
	return parsed
}

func getCSV(key string, fallback string) []string {
	val := os.Getenv(key)
	if val == "" {
		val = fallback
	}
	if val == "" {
		return nil
	}
	var res []string
	for _, item := range strings.Split(val, ",") {
		trimmed := strings.TrimSpace(item)
		if trimmed != "" {
			res = append(res, trimmed)
		}
	}
	return res
}

func getBool(key string, fallback bool) bool {
	val := os.Getenv(key)
	if val == "" {
		return fallback
	}
	parsed, err := strconv.ParseBool(strings.TrimSpace(val))
	if err != nil {
		return fallback
	}
	return parsed
}

func getListenHost(key, fallback string) string {
	if host := strings.TrimSpace(os.Getenv(key)); host != "" {
		return host
	}
	return fallback
}

func getOrigin(key string) string {
	val := strings.TrimRight(strings.TrimSpace(os.Getenv(key)), "/")
	if val == "" {
		return ""
	}
	u, err := url.Parse(val)
	if err != nil || (u.Scheme != "http" && u.Scheme != "https") || u.Host == "" || u.Path != "" || u.RawQuery != "" || u.Fragment != "" || u.User != nil {
		log.Printf("%s %q is not an http(s) origin; ignoring", key, val)
		return ""
	}
	return val
}

// IsAllowedOrigin deliberately does not support a wildcard. Browser clients
// must be explicitly named; native clients send no Origin header.
func IsAllowedOrigin(origin string) bool {
	for _, allowed := range AllowedOrigins {
		if origin == allowed {
			return true
		}
	}
	return false
}

// MaxPartyMembers is the largest party size the protocol allows (the owner's group is 4-6 people,
// with friends and family about 15). A host may set a party anywhere from 2 up to this.
const MaxPartyMembers = 15

// Browsers that may use the Jam server unless JAM_ALLOWED_ORIGINS says otherwise:
// the owner's web player and local development. Native apps send no Origin.
const defaultAllowedOrigins = "https://yashaswahuh.is-a.dev,http://localhost,http://localhost:5173"

var (
	// StatsEnabled turns the open-app counter back on (POST /api/presence,
	// GET /api/stats/live and its badge). Violence keeps it off: no listener
	// stats, no install tracking.
	StatsEnabled         = getBool("JAM_ENABLE_STATS", false)
	MaxMembers           = getInt("JAM_MAX_MEMBERS", 5)
	StateHeartbeatMs     = getInt("JAM_STATE_HEARTBEAT_MS", 5000)
	PlayLeadMs           = getInt("JAM_PLAY_LEAD_MS", 350)
	DisconnectGraceMs    = int64(getInt("JAM_DISCONNECT_GRACE_MS", 45000))
	EmptyPartyTTLMs      = int64(getInt("JAM_EMPTY_PARTY_TTL_MS", 120000))
	PartyMaxAgeMs        = int64(getInt("JAM_PARTY_MAX_AGE_MS", 12*60*60*1000))
	ControlRatePerSecond = float64(getInt("JAM_CONTROL_RATE_PER_SECOND", 25))
	MaxUpcomingQueue     = getInt("JAM_MAX_UPCOMING_QUEUE", 25)
	MaxQueueLength       = getInt("JAM_MAX_QUEUE_LENGTH", 1+MaxUpcomingQueue)
	// Render Free has 0.1 CPU. Fifty rooms (at most 250 sockets) is a safe
	// starting ceiling; raise it only after measuring CPU and memory usage.
	MaxParties           = getInt("JAM_MAX_PARTIES", 50)
	CreateRatePerMinute  = getInt("JAM_CREATE_RATE_PER_MINUTE", 2)
	RateLimitMaxEntries  = getInt("JAM_RATE_LIMIT_MAX_ENTRIES", 10000)
	RequestMaxBytes      = int64(getInt("JAM_REQUEST_MAX_BYTES", 16*1024))
	WebSocketMaxBytes    = int64(getInt("JAM_WEBSOCKET_MAX_BYTES", 16*1024))
	ConnectionIdleMs     = int64(getInt("JAM_CONNECTION_IDLE_MS", 15*60*1000))
	FrameRatePerSecond   = float64(getInt("JAM_FRAME_RATE_PER_SECOND", 30))
	AllowedOrigins       = getCSV("JAM_ALLOWED_ORIGINS", defaultAllowedOrigins)
	TrustProxy           = getBool("JAM_TRUST_PROXY", false)
	PublicOrigin         = getOrigin("JAM_PUBLIC_ORIGIN")
	// Online friends are on hold, so the server has no friends API unless this is switched on.
	FriendsEnabled              = getBool("JAM_FRIENDS_ENABLED", false)
	// Online friends need DATABASE_URL (a Postgres connection string, read in main and never
	// logged). JAM_FRIENDS_IN_MEMORY offers them without one, for development.
	FriendsInMemory             = getBool("JAM_FRIENDS_IN_MEMORY", false)
	MaxFriendAccounts           = getInt("JAM_FRIENDS_MAX_ACCOUNTS", 5000)
	// FriendsMonthlyMB stops online friends for the rest of the month once their answers have
	// sent this many megabytes, so they cannot use up a free host's bandwidth and stop Jam.
	// 0 means no limit.
	FriendsMonthlyMB            = getInt("JAM_FRIENDS_MONTHLY_MB", 0)
	FriendRegisterRatePerMinute = getInt("JAM_FRIENDS_REGISTER_RATE_PER_MINUTE", 5)
	Port                 = getInt("PORT", 8000)
	ListenHost           = getListenHost("JAM_LISTEN_HOST", "0.0.0.0") // 127.0.0.1 behind a proxy on the same machine
)

// Open-app heartbeats. The interval is handed back on every ping, so it can be
// raised here under load without an app update. An install stays counted for
// one interval plus the grace period after its last ping.
var (
	PresenceIntervalSec     = getInt("JAM_PRESENCE_INTERVAL_SEC", 300)
	PresenceGraceSec        = getInt("JAM_PRESENCE_GRACE_SEC", 90)
	PresenceMaxEntries      = getInt("JAM_PRESENCE_MAX_ENTRIES", 200000)
	PresencePingsPerMinute  = getInt("JAM_PRESENCE_PINGS_PER_MINUTE", 20)
	PresenceRateLimitMaxIPs = getInt("JAM_PRESENCE_RATE_LIMIT_MAX_IPS", 100000)
)
