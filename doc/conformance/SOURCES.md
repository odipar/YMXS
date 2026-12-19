# The tunes

Select the tune in column two. Column three counts the header (SPEC.md
7.3) plus R + (R - RR) frames for a loop or R + 1 lines for play once,
ending with `{"result":-1}` (7.5).

`ConformanceTest` compares each record line by line with `records/`.
If a record is missing, the test writes it and fails.

**Which warnings are expected?** Only these cases break SPEC.md 6.

- `registers` writes R8 one row after starting its effect. Record the
  write (rule 1, 7.4).
- `four-timers`, `several` and `transformations` wrap with active timers
  (rule 1(d)). The last changes the mapping at the repeat row. Its unused
  Timer D remap still numbers the transformation (json.md 6.9). Omit D
  from `timers` and the frame record (json.md 6.8, SPEC.md 7.3, 7.4).
- `sync` requests voice A sync at row 5 while Timer A copies frame values
  on `syncToneA`. Record the sync but leave it to the effect (rule 1(f),
  3.9, 7.4).

| tune | of the file | lines | what it reaches |
|---|---|---|---|
| `four-rows` | 1 | 9 | the example of SPEC.md 7.6: a square on Timer A started, changed and stopped |
| `one-row` | 1 | 3 | one row, and the register columns it sets |
| `plays-once` | 1 | 6 | a tune that plays once: the record ends with its -1 line (7.5) |
| `four-timers` | 1 | 13 | the four timers, each started, one changed and one stopped; two run through the wrap |
| `sources` | 1 | 11 | three sources: one repeating to row 0, one to a row above it, one that plays once |
| `registers` | 1 | 7 | every register column, R7's six bits, and a row that sets a register an effect runs on (6.1) |
| `wrap` | 1 | 9 | six rows repeating to row 4, so the record wraps |
| `several` | 1 | 9 | targets of two and three registers, and the sources of two and three values a row they run (3.1.1, 3.2.1) |
| `multi` | 2 | 6 | a multi of two tunes: the record is of the second, at 60 Hz where the first is at 50 |
| `deferred` | 1 | 17 | a deferred start, recorded at the frame of its row (3.5, 7.4) |
| `transformations` | 1 | 12 | a start through a transformation, a fade of changes of the mapping, one at the repeat row, a target of three registers through a mapping, transformations of 16 entries and of 256, keys above the most of a register, two transformations of one name, equal entries under two names (3.6.2), and a remap on a timer no start runs, which reads as no operation (json.md 6.8); the file lists the transformations in another order than json.md 6.9 numbers them (3.6, 7.4) |
| `cuts` | 1 | 11 | a start under a cut, changes of the cut of a running effect, a deferred start under a cut of another source, and one source under two cuts on two timers (3.7, 7.4) |
| `copy-from-frame` | 1 | 11 | copy from frame on setR13, then on setBuzzer, and on setVoiceB through a mapping, its mapping and its cut changed, recorded as source 0 beside a source of the tune (3.8, 7.4) |
| `sync` | 1 | 17 | a row that syncs the three voices, copy from frame on syncToneA and on syncToneC through a transformation, a source of two rows on syncToneB, and a row that syncs a voice an effect runs on, the sync recorded as the frame leaves it to the effect (3.9, 7.4) |
| `even-syncs` | 1 | 17 | a file of version 11: copy from frame on syncToneA whose syncs are even on two rows, an even sync of voice B at a frame, and a row that lists voice C among its even syncs without a sync, each even sync recorded as a sync length of 2 (json.md 2.4, 3.9, 7.4) |
| `sync-steps` | 1 | 17 | copy from frame on syncToneA at sync lengths of 2, 8, 1 and 3, syncs of voice B at a frame at 3 and at 16 and of voice C at 1, and a row that has a sync length of voice C without a sync, recorded as lengths (3.9, 7.4) |
| `kept` | 1 | 17 | a file of version 13: a start that leaves its target and its rate to the values the timer keeps, a change on an idle timer, a change of the part of R8 on a timer outside the tune, a source no row starts and a transformation no part selects, copy from frame on syncVoiceA at a sync length the voice keeps, and runs of -1 (1.7, 3.6.3, 3.9, json.md 1.9, 7.4) |
| `claims` | 1 | 11 | a file of version 14: Timer C claimed at row 1 and at row 5 and restored with its stop at row 3, its start at row 5 on the target and the rate it keeps from before the restore, and Timer D claimed, started and restored on one row, beside Timer A implicit, recorded as claims and restores (1.10, 4.7, 7.4) |
