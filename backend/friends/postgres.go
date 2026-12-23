package friends

import (
	"context"
	"errors"
	"time"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"
)

// Postgres is the Store for a deployed server.
type Postgres struct {
	pool *pgxpool.Pool
}

const schema = `
CREATE TABLE IF NOT EXISTS violence_accounts (
	id           text PRIMARY KEY,
	display_name text NOT NULL,
	avatar_id    text NOT NULL,
	color        text NOT NULL
);
CREATE TABLE IF NOT EXISTS violence_relations (
	a         text NOT NULL REFERENCES violence_accounts(id) ON DELETE CASCADE,
	b         text NOT NULL REFERENCES violence_accounts(id) ON DELETE CASCADE,
	requester text NOT NULL,
	state     text NOT NULL CHECK (state IN ('pending', 'accepted', 'declined')),
	hidden    boolean NOT NULL DEFAULT false,
	PRIMARY KEY (a, b),
	CHECK (a < b)
);
CREATE TABLE IF NOT EXISTS violence_usage (
	month text PRIMARY KEY,
	bytes bigint NOT NULL
);`

// OpenPostgres prepares a pool for url. It does not connect yet, so that an unreachable
// database delays friends and nothing else.
func OpenPostgres(url string) (*Postgres, error) {
	config, err := pgxpool.ParseConfig(url)
	if err != nil {
		// The parser's own message can quote the address, password and all.
		return nil, errors.New("DATABASE_URL is not a Postgres connection string")
	}
	config.MaxConns = 4
	config.MinConns = 0
	config.MaxConnIdleTime = time.Minute
	// Hosted databases often sit behind a transaction pooler, which cannot keep prepared
	// statements.
	config.ConnConfig.DefaultQueryExecMode = pgx.QueryExecModeExec
	pool, err := pgxpool.NewWithConfig(context.Background(), config)
	if err != nil {
		return nil, err
	}
	return &Postgres{pool: pool}, nil
}

// Close releases the pool.
func (p *Postgres) Close() { p.pool.Close() }

// Load makes the tables if they are missing and reads them whole.
func (p *Postgres) Load(ctx context.Context) ([]Account, []Relation, error) {
	if _, err := p.pool.Exec(ctx, schema, pgx.QueryExecModeSimpleProtocol); err != nil {
		return nil, nil, err
	}
	rows, err := p.pool.Query(ctx, `SELECT id, display_name, avatar_id, color FROM violence_accounts`)
	if err != nil {
		return nil, nil, err
	}
	accounts, err := pgx.CollectRows(rows, func(row pgx.CollectableRow) (Account, error) {
		var a Account
		err := row.Scan(&a.ID, &a.DisplayName, &a.AvatarID, &a.Color)
		return a, err
	})
	if err != nil {
		return nil, nil, err
	}
	rows, err = p.pool.Query(ctx, `SELECT a, b, requester, state, hidden FROM violence_relations`)
	if err != nil {
		return nil, nil, err
	}
	relations, err := pgx.CollectRows(rows, func(row pgx.CollectableRow) (Relation, error) {
		var r Relation
		err := row.Scan(&r.A, &r.B, &r.Requester, &r.State, &r.Hidden)
		return r, err
	})
	if err != nil {
		return nil, nil, err
	}
	return accounts, relations, nil
}

func (p *Postgres) PutAccount(ctx context.Context, a Account) error {
	_, err := p.pool.Exec(ctx, `
		INSERT INTO violence_accounts (id, display_name, avatar_id, color) VALUES ($1, $2, $3, $4)
		ON CONFLICT (id) DO UPDATE SET display_name = $2, avatar_id = $3, color = $4`,
		a.ID, a.DisplayName, a.AvatarID, a.Color)
	return err
}

func (p *Postgres) DeleteAccount(ctx context.Context, id string) error {
	_, err := p.pool.Exec(ctx, `DELETE FROM violence_accounts WHERE id = $1`, id)
	return err
}

func (p *Postgres) PutRelation(ctx context.Context, r Relation) error {
	_, err := p.pool.Exec(ctx, `
		INSERT INTO violence_relations (a, b, requester, state, hidden) VALUES ($1, $2, $3, $4, $5)
		ON CONFLICT (a, b) DO UPDATE SET requester = $3, state = $4, hidden = $5`,
		r.A, r.B, r.Requester, r.State, r.Hidden)
	return err
}

func (p *Postgres) DeleteRelation(ctx context.Context, a, b string) error {
	_, err := p.pool.Exec(ctx, `DELETE FROM violence_relations WHERE a = $1 AND b = $2`, a, b)
	return err
}

func (p *Postgres) Usage(ctx context.Context, month string) (int64, error) {
	var bytes int64
	err := p.pool.QueryRow(ctx, `SELECT bytes FROM violence_usage WHERE month = $1`, month).Scan(&bytes)
	if errors.Is(err, pgx.ErrNoRows) {
		return 0, nil
	}
	return bytes, err
}

func (p *Postgres) AddUsage(ctx context.Context, month string, bytes int64) error {
	_, err := p.pool.Exec(ctx, `
		INSERT INTO violence_usage (month, bytes) VALUES ($1, $2)
		ON CONFLICT (month) DO UPDATE SET bytes = violence_usage.bytes + $2`,
		month, bytes)
	return err
}
