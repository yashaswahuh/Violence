// Package friends is the online half of the apps' friends list: requests, who is a friend of
// whom, what a friend is listening to, and invitations into a Jam.
//
// There are no passwords and no stored credentials. A device makes a secret key; its public id
// is a one-way hash of that key (IDFromKey). Presenting the key is therefore the whole of signing
// in, nobody can claim an id they do not hold the key of, and a copy of the database is no help to
// anybody who wants to act as one of the people in it.
package friends

import (
	"crypto/sha256"
	"encoding/hex"
	"strings"
)

// KeyLength is how many characters a key has: 26 of 32 symbols is 130 random bits.
const KeyLength = 26

// Crockford's base32: no I, L, O or U, so a key copied by hand survives.
const keyAlphabet = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

const idDomain = "violence-friends-id-v1:"

// NormalizeKey reads a key as a person may have typed it (lower case, spaces, dashes, O for 0,
// I or L for 1). The second result is false if what is left is not a key.
func NormalizeKey(raw string) (string, bool) {
	var b strings.Builder
	for _, r := range strings.ToUpper(raw) {
		switch r {
		case ' ', '-':
			continue
		case 'O':
			r = '0'
		case 'I', 'L':
			r = '1'
		}
		if !strings.ContainsRune(keyAlphabet, r) || b.Len() >= KeyLength {
			return "", false
		}
		b.WriteRune(r)
	}
	if b.Len() != KeyLength {
		return "", false
	}
	return b.String(), true
}

// IDFromKey is the public id belonging to a normalised key, shaped like a UUID (version 8) so it
// fits wherever the apps already carry a profile id. The apps compute the same value; see
// FriendsKey in the shared module, and keep the two in step.
func IDFromKey(key string) string {
	sum := sha256.Sum256([]byte(idDomain + key))
	b := sum[:16]
	b[6] = b[6]&0x0f | 0x80
	b[8] = b[8]&0x3f | 0x80
	h := hex.EncodeToString(b)
	return h[0:8] + "-" + h[8:12] + "-" + h[12:16] + "-" + h[16:20] + "-" + h[20:32]
}
