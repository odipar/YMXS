// Package text reads and writes a structure in JSON (doc/json.md).
package text

import (
	"github.com/odipar/ymxs/go/internal/text"
	"github.com/odipar/ymxs/go/ymxs"
)

// Decoded returns the text of a file in UTF-8. The error has the line, from
// 1, and the first wrong byte (json.md 1.3, csv.md 1.2).
func Decoded(file []byte) (string, error) {
	return text.Decoded(file)
}

// ReadAll returns every multi in the text. Several files can come one after
// another in one stream.
func ReadAll(said string) ([]ymxs.Multi, error) {
	return text.ReadAll(said)
}

// Read returns the first multi in the text, and ignores what follows it.
func Read(said string) (ymxs.Multi, error) {
	return text.Read(said)
}

// Write returns the multi as JSON text, with a line feed at the end.
func Write(multi ymxs.Multi) string {
	return text.Write(multi)
}
