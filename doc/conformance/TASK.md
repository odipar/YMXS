# Implement a YMXS recorder

**1. Read** `SPEC.md` for the tune structure and frame rules, and
`json.md` for the input encoding. Use only these documents.

**2. Write** `record.py` in this directory. Run it as

    python3 record.py tunes/NAME.json T

Number tunes from 1. For tune T, emit the header (SPEC.md 7.3) and one
line per frame (7.4). Count the header plus R + (R - RR) frames
for a loop or R + 1 frames for play once, ending with `{"result":-1}`
(7.5).

Use decimal integers, specified key order and a line feed per line. Insert
keys in order and use `json.dumps(entry, separators=(",", ":"))` with
default `sort_keys`.

**3. Inputs.** Record the listed tunes even if the checker warns.

Warnings concern SPEC.md 6. Record writes in `registers` and sync in
`sync` even when effects use the same registers. `four-timers` and
`several` wrap with active timers. `transformations` changes a mapping
at the repeat row and remaps a timer without a start.

| File | Tune | Lines | Warning |
|---|---:|---:|---|
| `four-rows.json` | 1 | 9 | - |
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

**4. Comparison.** A difference of one byte fails the case. The test
compares complete records and excludes execution time.

**5. Submit two files with the recorder.**

- `READ.md` lists every file and page consulted, including any
  implementation.
- In `NOTES.md`, list each ambiguity with the section, missing rule,
  assumption and proposed wording. Mark the entry **decides output** if
  the assumption affects a byte, or **leaves output as it is** otherwise.
