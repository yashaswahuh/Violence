package friends

import (
	"context"
	"os"
	"testing"
)

// Runs against a real database when one is offered:
//
//	FRIENDS_TEST_DATABASE_URL=postgres://… go test ./friends/
//
// It empties the friends tables, so never point it at a database anybody is using.
func TestPostgres(t *testing.T) {
	url := os.Getenv("FRIENDS_TEST_DATABASE_URL")
	if url == "" {
		t.Skip("FRIENDS_TEST_DATABASE_URL is not set")
	}
	ctx := context.Background()
	store, err := OpenPostgres(url)
	if err != nil {
		t.Fatal(err)
	}
	defer store.Close()
	if _, _, err := store.Load(ctx); err != nil {
		t.Fatal(err)
	}
	if _, err := store.pool.Exec(ctx, `DELETE FROM violence_accounts`); err != nil {
		t.Fatal(err)
	}

	first := newService(t, store)
	register(t, first, alice, "Alice ☕ 'quoted'")
	register(t, first, bob, "Bob")
	register(t, first, carol, "Carol")
	befriend(t, first, alice, bob)
	ask(t, first, carol, alice, StatePending)
	if err := first.Remove(ctx, alice, carol); err != nil {
		t.Fatal(err)
	}
	if _, err := first.Update(ctx, bob, "Bobby", "cat", "000000"); err != nil {
		t.Fatal(err)
	}

	// A restarted server reads the same lists back.
	second := newService(t, store)
	want(t, second, alice, "Bobby||")
	want(t, second, bob, "Alice ☕ 'quoted'||")
	want(t, second, carol, "||Alice ☕ 'quoted'")

	if err := second.Remove(ctx, bob, alice); err != nil {
		t.Fatal(err)
	}
	if err := second.Delete(ctx, alice); err != nil {
		t.Fatal(err)
	}
	third := newService(t, store)
	want(t, third, bob, "||")
	want(t, third, carol, "||")
	if _, ok := third.Account(alice); ok {
		t.Fatal("a deleted account came back")
	}

	if _, err := store.pool.Exec(ctx, `DELETE FROM violence_usage`); err != nil {
		t.Fatal(err)
	}
	if used, err := store.Usage(ctx, "2026-12"); err != nil || used != 0 {
		t.Fatalf("unused month: %d %v", used, err)
	}
	for _, bytes := range []int64{1200, 34} {
		if err := store.AddUsage(ctx, "2026-12", bytes); err != nil {
			t.Fatal(err)
		}
	}
	if used, err := store.Usage(ctx, "2026-12"); err != nil || used != 1234 {
		t.Fatalf("counted %d %v", used, err)
	}
}
