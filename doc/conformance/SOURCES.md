# Conformance cases

The subject of each tune, for reading a difference. An implementer who
tests the documents does not see this file.
[TASK.md](TASK.md) has the tune numbers, line counts and warnings.

| Case | Coverage |
|---|---|
| `four-rows` | Start, change and stop a square on Timer A. The tune of SPEC.md 7.6, with the tone of voice A off in rows 1 and 2, which breaks rule 5. |
| `one-row` | One row with register writes. |
| `plays-once` | Play once and end with the `-1` record (7.5). |
| `four-timers` | Start all timers, change one, stop two and keep two running across wrap (rule 1(d)). |
| `sources` | Repeat from row 0 or a later row, or play once. |
| `registers` | Write every register, including R7's six bits. Write R8 one row after starting its effect (rule 1, 6.1). |
| `wrap` | Six rows, repeating from row 4. |
| `several` | Targets and sources of width two and three (3.1.1, 3.2.1). Active timers at wrap (rule 1(d)). |
| `multi` | Select the second tune (60 Hz) after the first (50 Hz). |
| `deferred` | Record a deferred start in its row's frame (3.5, 7.4). |
| `transformations` | Fade across wrap. Change the mapping at repeat (rule 1(d)). Map three registers and use keys above register limits. Check duplicate names, equal entries under different names and numbering independent of file order (3.6.1, json.md 6.9). A remap on unused Timer D assigns a transformation number. D stays out of `timers` and the frame record (json.md 6.8, SPEC.md 7.3, 7.4). |
| `cuts` | Start, recut, defer a different source under a cut and use two cuts of one source on different timers (3.7). |
| `copy-from-frame` | Copy on setR13, setBuzzer and mapped setVoiceB. Change mapping and cut. Record source 0 beside a stored source (3.8). |
| `sync` | Sync all voices. Copy on syncToneA and mapped syncToneC. Use two rows on syncToneB. At row 5 record the voice A sync and leave it to Timer A (rule 1(f), 3.9). |
| `even-syncs` | Version 11. Length 2 on `syncToneA` at rows 2 and 3, B at 4 and C at 6. Record C's length without a sync (json.md 2.4, SPEC.md 7.4). |
| `sync-steps` | Copy on syncToneA at lengths 2, 8, 1 and 3. Sync B at 3 and 16 and C at 1. Set a C length without sync (3.9). |
| `kept` | Version 13. Keep target, rate and syncVoiceA length. Set idle Timer B's rate. Record Timer D's R8 mapping change even though D is outside the tune. Include an unused source and transformation and runs of -1 (1.7, 3.6.3, 3.9, json.md 1.9). |
| `claims` | Version 15. Claim C at rows 1 and 5, stop and restore it at 3. Reuse its target and rate at 5. Claim, start and restore D on one row alongside implicit A (1.10, 4.7, json.md 6.1). |
| `pitch` | Version 16. Both scales, four detunes, and effects on `pitchToneA`, `pitchToneB` and `pitchBuzzer`. Change the note alone, the detune alone, both, and both on idle Timer B. Start with the kept note and detune, and once without `placeReset` on a longer source. Change the note with a new count, and reset the place alone. Start Timers A and B again on the repeat row. Timer B has a mapping part for R3, and its starts record mapping 0 (3.10, 7.4, json.md 6.1). |
| `pitch-mapping` | Version 17. `pitchToneA` with a level part from its start, two other parts later and part 0. Its source has five levels, and under one of these parts a detune of three. A deferred start on `pitchToneB` with another level part than the effect that runs, and a change of the level part in the next row. A shape part for `pitchBuzzer`, set on idle Timer C beside a part for R13, and changed with the level part while the effect runs. The start of Timer C records other parts after the wrap (3.6.3, 3.10.4, 7.4, json.md 6.7). |
