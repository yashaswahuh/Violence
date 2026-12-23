package friends

import "context"

// Store is where accounts and relations outlive the process. Nothing else is stored.
type Store interface {
	Load(ctx context.Context) ([]Account, []Relation, error)
	PutAccount(ctx context.Context, a Account) error
	// DeleteAccount removes the account and every relation it is part of.
	DeleteAccount(ctx context.Context, id string) error
	PutRelation(ctx context.Context, r Relation) error
	DeleteRelation(ctx context.Context, a, b string) error
	// Usage is how many bytes friends have sent in month ("2006-01"); AddUsage adds to it.
	Usage(ctx context.Context, month string) (int64, error)
	AddUsage(ctx context.Context, month string, bytes int64) error
}

// Forgetful keeps nothing: friends last only as long as the process. For local development and
// tests, never for a deployed server.
type Forgetful struct{}

func (Forgetful) Load(context.Context) ([]Account, []Relation, error)  { return nil, nil, nil }
func (Forgetful) PutAccount(context.Context, Account) error            { return nil }
func (Forgetful) DeleteAccount(context.Context, string) error          { return nil }
func (Forgetful) PutRelation(context.Context, Relation) error          { return nil }
func (Forgetful) DeleteRelation(context.Context, string, string) error { return nil }
func (Forgetful) Usage(context.Context, string) (int64, error)         { return 0, nil }
func (Forgetful) AddUsage(context.Context, string, int64) error        { return nil }
