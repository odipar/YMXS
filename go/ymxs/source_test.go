package ymxs

import "testing"

// Two sources are equal where they have one name, equal rows and one repeat
// row. Two tables of one length and repeat whose rows begin at one element
// of one array are equal without a read of the rows; any other pair of
// tables of one length and repeat is read row by row up to the first row
// that differs.
func TestSourceEqualReadsTheRowsOfTwoArraysAlone(t *testing.T) {
	x := [][]int{{1}, {2}, {3}, {4}}
	copied := func(rows [][]int) [][]int {
		out := make([][]int, len(rows))
		for at, row := range rows {
			out[at] = append([]int(nil), row...)
		}
		return out
	}
	pairs := [][]int{{1, 2}, {3, 4}}
	source := func(named string, table Table[[]int]) Source {
		return Source{Name: named, Table: table}
	}
	for _, one := range []struct {
		named string
		a, b  Source
		equal bool
		read  int
	}{
		{"one array at one length", source("s", Repeating(x[:3], 0)),
			source("s", Repeating(x[:3], 0)), true, 0},
		{"one array cut to two lengths", source("s", Repeating(x[:3], 0)),
			source("s", Repeating(x[:2], 0)), false, 0},
		{"one array from offset 1", source("s", Repeating(x[1:], 0)),
			source("s", Repeating(x[:3], 0)), false, 1},
		{"a copy of the array from offset 1", source("s", Repeating(x[1:], 0)),
			source("s", Repeating(copied(x[1:]), 0)), true, 3},
		{"a copy that differs in the last row", source("s", Repeating(x, 0)),
			source("s", Repeating([][]int{{1}, {2}, {3}, {5}}, 0)), false, 4},
		{"once against repeating", source("s", Once(x)), source("s", Repeating(x, 0)),
			false, 0},
		{"repeating to row 0 against row 1", source("s", Repeating(x, 0)),
			source("s", Repeating(x, 1)), false, 0},
		{"two names over one array", source("s", Repeating(x, 0)),
			source("t", Repeating(x, 0)), false, 0},
		{"one value a row against two under one name", source("s", Repeating(x[:2], 0)),
			source("s", Repeating(pairs, 0)), false, 1},
		{"two values a row and a copy", source("p", Once(pairs)),
			source("p", Once(copied(pairs))), true, 2},
		{"two empty tables", source("s", Once([][]int{})), source("s", Once[[]int](nil)),
			true, 0},
	} {
		for _, order := range [][2]Source{{one.a, one.b}, {one.b, one.a}} {
			equal, read := sourceEqual(order[0], order[1])
			if equal != one.equal || read != one.read ||
				SourceEqual(order[0], order[1]) != one.equal {
				t.Errorf("%s: equal %v after %d rows read, and the sources are equal %v"+
					" after %d", one.named, equal, read, one.equal, one.read)
			}
		}
	}
}
