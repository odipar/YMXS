# The task

Implement a recorder of a structure from the specification.

**1. The documents.** `SPEC.md` in this directory defines the structure:
what a tune is, what each register reaches, how a rate is reckoned, what a
frame does with a row, and the record of section 7. `json.md` beside it
defines the form the tunes of this kit are written in. Read both.

**2. What to produce.** `record.py` in this directory, run as

    python3 record.py tunes/NAME.json T

It prints the record `SPEC.md` 7 defines for tune T of that file, T being
1 for the first tune: the first line of 7.3, then one line a frame (7.4),
ending with a line feed. The lines are as many as the table below has,
the count 7.5 defines where a host omits it.

The output is compared with the reference byte for byte: each line as 7.2
lays it out, integers in decimal, the keys of each object in the order
section 7 lists them, and a line feed ending each line. In Python that is
`json.dumps(entry, separators=(",", ":"))` over dicts filled in that
order, `sort_keys` left at its default.

**3. The tunes.** Each is a `.json` under `tunes/`; `SOURCES.md` lists
what each reaches and is left out of a run against this kit, since the
record of a tune beside it has the lines a recorder produces.
`four-timers.json`, `registers.json`, `several.json`,
`transformations.json` and `sync.json` break a rule of `SPEC.md` 6, which
a checker reports as a warning, and every other tune satisfies every rule:
`registers.json` sets a register an effect runs on, and the frame's line
records the write (7.4); `four-timers.json` and `several.json` wrap with
timers running; `transformations.json` wraps with a timer running whose
mapping its repeat row changes, and remaps a timer no start runs;
`sync.json` syncs a voice an effect runs on, and the frame's line records
the sync (7.4).

| file | the tune of it | lines |
|---|---|---:|
| `four-rows.json` | 1 | 9 |
| `one-row.json` | 1 | 3 |
| `plays-once.json` | 1 | 6 |
| `four-timers.json` | 1 | 13 |
| `sources.json` | 1 | 11 |
| `registers.json` | 1 | 7 |
| `wrap.json` | 1 | 9 |
| `several.json` | 1 | 9 |
| `multi.json` | 2 | 6 |
| `deferred.json` | 1 | 17 |
| `transformations.json` | 1 | 12 |
| `cuts.json` | 1 | 11 |
| `copy-from-frame.json` | 1 | 11 |
| `sync.json` | 1 | 17 |
| `even-syncs.json` | 1 | 17 |
| `sync-steps.json` | 1 | 17 |
| `kept.json` | 1 | 17 |
| `claims.json` | 1 | 11 |

**4. The rules.**

- `SPEC.md` and `json.md` define the format. A reader of this kit reads
  the tunes those two define and produces the record of section 7.
- The lines a reader writes are compared with the reference whole. A line
  that differs in one byte fails the tune.
- How fast a recorder runs, and how it is called, are outside this kit.

**5. Also produce.** `READ.md`: every file and page read, listed; where
an implementation of anything was read, the list names it.

`NOTES.md`: every place the specification left a choice. For each, the
section, what it omits, what was assumed, and the wording proposed. Mark
each entry **decides output** or **leaves output as it is**, by whether
the assumption changed a byte emitted.
