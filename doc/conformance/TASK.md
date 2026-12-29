# Implement a YMXS recorder

A recorder reads a tune and writes, for each frame, what a player does in
it. This task tests the two documents: write the recorder from them alone.

**1. Read** `SPEC.md` for the structure of a tune and the rules of a
frame, and `json.md` for the input files. Use only these documents.

**2. Write** `record.py` in this directory. Run it as

    python3 record.py tunes/NAME.json T

T is the number of the tune in the file, from 1. The output is the header
(SPEC.md 7.3) and then a line for each frame (7.4). The number of frames
is the default of 7.5: R + (R - RR) for a tune that repeats, and R + 1 for
one that plays once, whose last line is `{"result":-1}`.

Numbers are decimal integers, the keys have the order of SPEC.md 7, and
each line ends with a line feed. In Python, insert the keys in that order
and use `json.dumps(entry, separators=(",", ":"))` with the default
`sort_keys`.

**3. Inputs.** This table has the tune number and the number of output
lines, the header included, for each file. A tune with a warning breaks a
rule of SPEC.md 6. Record it as any other.

- In the tunes `registers` and `sync` a row writes a register, or syncs a
  voice, that an effect runs on. The record has that write or sync.
- In `four-rows` and `registers` a row sets a period while the tone or the
  noise is silent. The record has that write too.
- In `four-timers` and `several` timers still run at the wrap. In
  `four-timers` a timer also plays on the noise period while the noise is
  silent.
- In `transformations` the repeat row changes a mapping, and a row changes
  the mapping of a timer that never starts.

| File | Tune | Lines | Warning |
|---|---:|---:|---|
| `four-rows.json` | 1 | 9 | Yes |
| `one-row.json` | 1 | 3 | - |
| `plays-once.json` | 1 | 6 | - |
| `four-timers.json` | 1 | 13 | Yes |
| `sources.json` | 1 | 11 | - |
| `registers.json` | 1 | 7 | Yes |
| `wrap.json` | 1 | 9 | - |
| `several.json` | 1 | 9 | Yes |
| `multi.json` | 2 | 6 | - |
| `deferred.json` | 1 | 17 | - |
| `transformations.json` | 1 | 12 | Yes |
| `cuts.json` | 1 | 11 | - |
| `copy-from-frame.json` | 1 | 11 | - |
| `sync.json` | 1 | 17 | Yes |
| `even-syncs.json` | 1 | 17 | - |
| `sync-steps.json` | 1 | 17 | - |
| `kept.json` | 1 | 17 | - |
| `claims.json` | 1 | 11 | - |
| `pitch.json` | 1 | 16 | - |
| `pitch-mapping.json` | 1 | 16 | - |

**4. Comparison.** Your output is compared with a reference, byte for
byte. One different byte fails the case. The running time does not count.

**5. Submit two files with the recorder.**

- `READ.md` lists every file and page you read, and any implementation
  among them.
- `NOTES.md` lists every place where the documents left you to guess: the
  section, the rule that is missing, what you assumed, and the wording you
  propose. Mark the entry **decides output** where another
  guess would change a byte, and **leaves output as it is** otherwise.
