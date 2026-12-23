package friends

import (
	"context"
	"log"
	"sync"
	"time"
)

// headerBytes is roughly what the headers of one answer add on the wire. Hosts count them too.
const headerBytes = 250

// allowanceSaveEvery is how often the count is written down. Each write wakes a sleeping free
// database for a few minutes, so this stays rare.
const allowanceSaveEvery = 30 * time.Minute

// Allowance stops online friends for the rest of a calendar month (UTC) once their answers have
// used a set number of bytes, so that friends alone can never spend a free host's monthly
// bandwidth and take Jam down with them. The count is kept in the store and survives restarts.
type Allowance struct {
	limit int64
	store Store
	now   func() time.Time

	mu      sync.Mutex
	month   string
	used    int64
	unsaved int64
}

// NewAllowance allows limit bytes a month; limit <= 0 allows any amount and keeps no count.
func NewAllowance(store Store, limit int64) *Allowance {
	return &Allowance{limit: limit, store: store, now: time.Now}
}

func (a *Allowance) monthNow() string { return a.now().UTC().Format("2006-01") }

// load reads this month's count. Called once the store answers.
func (a *Allowance) load(ctx context.Context) error {
	if a == nil || a.limit <= 0 {
		return nil
	}
	month := a.monthNow()
	used, err := a.store.Usage(ctx, month)
	if err != nil {
		return err
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	if a.month == month {
		a.used += used
	} else {
		a.month, a.used, a.unsaved = month, used, 0
	}
	return nil
}

// Spent reports whether this month's bytes are used up.
func (a *Allowance) Spent() bool {
	if a == nil || a.limit <= 0 {
		return false
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	a.rollLocked()
	return a.used >= a.limit
}

// Add counts bytes sent.
func (a *Allowance) Add(bytes int64) {
	if a == nil || a.limit <= 0 {
		return
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	a.rollLocked()
	a.used += bytes
	a.unsaved += bytes
}

func (a *Allowance) rollLocked() {
	if month := a.monthNow(); month != a.month {
		// What was not yet saved belonged to the old month, which no longer matters.
		a.month, a.used, a.unsaved = month, 0, 0
	}
}

// Save writes down what has been counted since the last save.
func (a *Allowance) Save(ctx context.Context) {
	if a == nil || a.limit <= 0 {
		return
	}
	a.mu.Lock()
	month, bytes := a.month, a.unsaved
	a.unsaved = 0
	a.mu.Unlock()
	if bytes == 0 || month == "" {
		return
	}
	if err := a.store.AddUsage(ctx, month, bytes); err != nil {
		log.Printf("friends: could not save the bandwidth count: %v", err)
		a.mu.Lock()
		if a.month == month {
			a.unsaved += bytes
		}
		a.mu.Unlock()
	}
}

// KeepSaving saves now and then until ctx ends.
func (a *Allowance) KeepSaving(ctx context.Context) {
	if a == nil || a.limit <= 0 {
		return
	}
	ticker := time.NewTicker(allowanceSaveEvery)
	defer ticker.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
			save, cancel := context.WithTimeout(context.Background(), 20*time.Second)
			a.Save(save)
			cancel()
		}
	}
}
