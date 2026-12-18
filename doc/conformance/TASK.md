# Implement a YMXS recorder

**1. Read** `SPEC.md` for the tune structure and frame rules, and
`json.md` for the input encoding. Use only these documents.

**2. Write** `record.py` in this directory. Run it as

    python3 record.py tunes/NAME.json T

Select tune T, numbering from 1. Write the header (SPEC.md 7.3) and one
line per frame (7.4). The table includes the header in the total (7.5).

Use decimal integers, the specified key order and a final line feed on
every line. In Python, insert keys in order and use
`json.dumps(entry, separators=(",", ":"))` with the default `sort_keys`.

**3. Inputs.** Record the listed tunes even if the checker warns.

`four-timers.json`, `registers.json`, `several.json`,
`transformations.json` and `sync.json` break a rule of SPEC.md 6.
The other tunes satisfy every rule. Record the writes in `registers`
and the sync in `sync` even when effects use the same registers.
`four-timers` and `several` wrap with timers running. `transformations`
changes a running timer's mapping at the repeat row and remaps a
timer without a start.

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

**4. Comparison.** A difference of one byte fails the case. The test
compares complete records and excludes execution time.

**5. Submit two files with the recorder.**

- `READ.md` lists every file and page consulted, including any
  implementation.
- `NOTES.md` lists each ambiguity, section, missing rule, assumption
  and proposed wording. Mark it **decides output** if it affects a
  byte, or **leaves output as it is** otherwise.
