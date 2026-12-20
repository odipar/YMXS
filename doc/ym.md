# Importing a YM dump

[`ym-to-ymxs`](tools.md#9-ym-to-ymxs) converts each frame to a tune
row. For repeated passages see [repeat options](#8-the-tune). For
a missing effect, check [slot decoding](#4-the-slots) and
[preemption](#7-the-effects-of-a-row).

The [YMXS specification](SPEC.md) defines the resulting tune.
The original dump measurements used these import rules.

---

## 1. Definitions

**1.1** The first four bytes identify the *dump* format. It contains
F frames. Read multibyte fields most significant byte first except in
archive headers (2.5).

| Format | Before the frames | Registers per frame |
|---|---|---|
| YM5! or YM6! | Header, D samples and three strings (2.1) | R0 to R15 |
| YM3! or YM3b | Four format bytes (2.6) | R0 to R13 |

**1.2** A *frame* represents one player call. For YM3, set both
I/O ports R14 and R15 to 0.

**1.3** Two effect *slots* use the high bits of four registers and
the two ports (4). Each active slot specifies kind, voice, target,
data value, prescaler and count.

**1.4** Each of D digidrum *samples* contains S bytes, one level per byte.

**1.5** A *level* is 0 to 15.

**1.6** The *repeat row* RR is the loop start (8.2). For play once, RR =
F, past the last row.

---

## 2. The layout of a dump

**2.1 The header.**

| offset | bytes | value |
|---|---|---|
| 0 | 4 | `YM5!` or `YM6!` |
| 4 | 8 | `LeOnArD!` |
| 12 | 4 | Frame count F |
| 16 | 4 | Attributes. Read bits 0 (2.4) and 2 (2.2) only. |
| 20 | 2 | Sample count D |
| 22 | 4 | Master clock (skip) |
| 26 | 2 | Player call rate H in Hz |
| 28 | 4 | Loop frame L |
| 32 | 2 | Extra byte count E |
| 34 | E | Extra data (skip) |

**2.2 Samples.** After the extra data, read D samples in order. Each
starts with a 4-byte length S followed by S bytes. Extract one level
per byte from the low four bits if attribute bit 2 is set, otherwise
from the high four bits.

**2.3 Strings.** Next read name, author and comment as ISO 8859-1.
Require a zero byte after each string. Discard the comment.

**2.4 Frames.** Read 16 × F bytes after the strings. For frame f
(0 to F - 1) and register r (0 to 15), use these byte offsets from
the start of the frame data. Ignore trailing bytes.

| Attribute bit 0 | Layout | Offset |
|---|---|---|
| Set | One vector per register | r × F + f |
| Clear | One record per frame | 16 × f + r |

**2.5 An archive.** Treat input as LHA if it has at least 22 bytes, byte
0 is nonzero, bytes 2 to 4 are `-lh` and byte 6 is `-`. Read only the
first member. Its level 0 header uses these offsets.

| Bytes | Field |
|---|---|
| 0 | Header size Hdr |
| 1 | Sum of bytes 2 through Hdr + 1 modulo 256 |
| 2 to 6 | Method |
| 7 to 10 | Packed size, least significant byte first |
| 11 to 14 | Unpacked size, least significant byte first |
| 20 | Level, 0 |

Data starts at Hdr + 2. Produce the unpacked byte count.

- `-lh0-` copies stored bytes. Reject a count larger than the remaining
  input (3.1).
- `-lh5-` uses an 8,192-byte dictionary and matches of 3 to 256 bytes.
  Each Huffman block starts with a 16-bit code count and three
  code-length tables of 19, 510 and 14 symbols.

**2.6 A YM3 dump.** After `YM3!` or `YM3b` read fourteen F-byte vectors,
one per register in frame order 0 to F - 1. For `YM3b`, the final 4
bytes encode L. Subtract the signature and any L field before dividing
the remaining size by 14. Reject a remainder (3). Skip data beyond the
frames and any L field.

Both formats have empty name and author, D = 0 and H = 50. For
`YM3!`, L = 0. R14 and R15 are 0 on every frame, so all slots are
off (4.2).

---

## 3. What is an error of a dump

Report the first error on standard error. Exit 1 with empty standard
output (tools.md 4.1). Unpack any archive first (2.5, 3.1), then check
the format. For YM3 check only the frame data (2.6). For YM5 and YM6
read header fields in offset order, then samples and strings. Check
F and H after the strings, then check frame size.

| Report | Condition |
|---|---|
| `not a YM3!, YM3b, YM5! or YM6! dump: it opens with "XXXX"` | Unknown format. Decode bytes 0 to 3 as ASCII, replacing each byte above 127 with U+FFFD. |
| `the frames of a YM3! dump are B bytes, and a frame is 14 bytes` | Frame data length B is zero or indivisible by 14. For `YM3b` use that signature in the message and exclude the final 4 bytes from B. |
| `the check string after YM5! is not there` | Bytes 4 to 11 differ from `LeOnArD!`. For `YM6!` use that signature in the message. |
| `a header field declares B bytes and L are left` | L < B. Read 4 bytes at offset 0, 8 at offset 4 and all other fields and sample lengths in 2-byte units (B = 2). |
| `the extra data declares E bytes and L are left` | L < E |
| `digidrum N declares S bytes and the file is shorter than that` | Sample N (from 0) exceeds remaining bytes |
| `a header string with no zero after it` | Unterminated string |
| `a frame count of F` | F is 0 or above 2,147,483,647 |
| `a player frequency of H Hz` | H is 0 |
| `the frames declares B bytes and L are left` | B = 16 × F exceeds L bytes left |
| `this is an archive with a dump inside, and it does not unpack: <reason>` | Archive error (3.1) |

**3.1 Archive errors.** Substitute the reason below for `<reason>`.

| Reason | Condition |
|---|---|
| `LHA header extends beyond the file` | Hdr + 2 exceeds file length |
| `LHA header level N; YM archives use level 0` | Byte 20 is N ≠ 0 |
| `LHA header checksum mismatch` | Incorrect sum (2.5) |
| `LHA member is truncated` | Packed size negative or larger than remaining input, or stored member's unpacked size exceeds remaining input |
| `LHA member claims a negative size` | Negative unpacked size |
| `unsupported LHA method <method>` | Method other than `-lh0-` or `-lh5-` |

---

## 4. The slots

**4.1** Read these fields from each frame.

| slot | code | prescaler | count | timer |
|---|---|---|---|---|
| 0 | R1, bits 7 to 4 | R6, bits 7 to 5 | R14 | A |
| 1 | R3, bits 7 to 4 | R8, bits 7 to 5 | R15 | D |

**4.2** Clear the low four bits of the code byte. The slot is off
if the voice selector, prescaler selector or count is 0. Otherwise
decode these fields in order.

| Field | Rule |
|---|---|
| Voice | Code bits 5 and 4 select 1 = A, 2 = B, 3 = C. Subtract 1 for voice number v (0 to 2). |
| Prescaler | Selectors 1 to 7 map to 4, 10, 16, 50, 64, 100 and 200 respectively. |
| Count | Unsigned byte, 1 to 255 |
| Kind in YM6! | Code bits 7 and 6 select 0 = square wave, 1 = recording, 2 = sinus, 3 = buzzer. |
| Kind in YM5! | Slot 0 = square wave, slot 1 = recording |
| Target | Buzzer uses `setR13`. Otherwise A, B and C use `setR8`, `setR9` and `setR10` respectively. |
| Data | Low five bits of the selected voice's volume register |

---

## 5. The sources

**5.1** Identify a source by kind and slot data. For a square wave or
buzzer, clear bit 4 of the data. For a recording, keep all five bits.

Create a source on the first frame with an active slot of that kind and
value. Reuse it for later matches. Number sources in order of first start
and select each by number (SPEC.md 1.9).

| kind, data N | name | values | repeat |
|---|---|---|---|
| a square wave | `square N` | N, 0 | row 0 |
| a buzzer | `buzzer N` | N | row 0 |
| a recording | `recording N` | the levels of sample N in order (2.2), then 13 | plays once |

Note: The final 13 leaves the volume near mid-scale to limit the
change on release.

**5.2 Dropped slots.** Turn off sinus slots and recordings with
N ≥ D for this frame. Count each dropped slot once (9).

---

## 6. The registers of a row

**6.1** In frame f, byte 255 for R13 means skip R13. Otherwise mask
register r (0 to 13) to its low bits.

| Registers | Bits |
|---|---|
| R0, R2, R4, R11, R12 | 8 |
| R1, R3, R5, R13 | 4 |
| R6, R8, R9, R10 | 5 |
| R7 | 6 |

**6.2** After resolving effects (7.5), mute tone and noise on each
recording voice v. Set R7 bits v and v + 3, 0 and 3 for A, 1 and 4 for
B, 2 and 5 for C.

**6.3** A register is *owned* in the resolved frame if it is the
target of a running square wave or recording.

**6.4** Track the *value last set* for R0 to R12. Clear this history
before frame 0 and before reading repeat-row registers.

- For an owned register, forget the last value and omit the write.
- Otherwise write and remember any new or previously absent value.

This writes every unowned register initially, at repeat and on release.

**6.5** Write R13 on every frame that specifies it (6.1).

---

## 7. The effects of a row

Track the *running* effect per slot. Before frame 0 both slots are off,
with prescaler 4 and count 0. The source, recording end frame and last
start kind and target are absent. Initialise the flag for running at
repeat to false. Process frames f from 0 to F - 1.

**7.1 At the repeat row.** When f = RR, clear register history (6.4) and
each slot's last start kind and target. Record whether each slot is
running.

**7.2 The slots.** Read both slots (4). Resolve active recording sources
first (5). Turn off any dropped slot.

**7.3 A square wave is preempted.** Process slot i = 0 then 1, skipping
inactive and recording slots. Use the other slot o as updated so far.

1. Slot o starts a recording on i's voice if active with a recording on
   that voice.
2. Slot o replaces its previous effect if active and step 1 is false.
3. Its previous recording still runs on i's voice if on that voice, f
   precedes its end, f differs from RR and step 2 is false.
4. If i is a square wave and step 1 or 3 applies, turn i off this frame
   and increment the preempted frame count (9). Otherwise resolve i's
   source and turn i off if dropped.

**7.4 The operation.** Process timers in slot order 0 then 1.

1. If i is off at RR before its running recording ends, count one
   recording cut at repeat (9).
2. If i is off before the recording ends and f differs from RR, let the
   recording continue unchanged.
3. Otherwise, if i is off and either its previous effect is active or
   f = RR, issue `Stop` and mark the slot off.
4. For active i, start at RR, on every recording, or when kind, target
   or source differs from the running slot. Apply the start rules below.
5. For active i without a start, if prescaler or count changed, issue
   `Change` with both values and both resets clear.
6. For active i, remember its prescaler and count as last written.

**Start rules.** Issue `Start` with target, source, prescaler, count,
identity mapping (SPEC.md 3.6.3) and whole table (SPEC.md 3.7.1).

- Set `timerReset` at RR, when previously off, or when the preceding
  recording reached or passed its end frame.
- Set `placeReset` except outside RR when both this and the last start
  are square waves on the same target.

Save the running slot, source and last start kind and target. For a
recording add its duration in frames to f using the source, prescaler,
count and H (SPEC.md 6.4).

**7.5 Ownership.** After 7.4, mark running square and recording targets
owned (6.3). For recordings set the R7 bits in 6.2.

**7.6 After the last frame**, if RR < F, remove a slot's `Stop` at RR
only if the slot was stopped on reaching RR and is stopped after the
last frame.

---

## 8. The tune

**8.1** Use name as title, author as composer, `ym-to-ymxs` as writer
and H as rate. Emit F rows. Row f combines the registers (6) and
operations (7) for frame f.

**8.2** The last `-rROW` overrides `-r` in any position. Accept ROW
from 0 to 2,147,483,647 even if ROW ≥ F (tools.md 9.2, 9.3). With
`-r` alone, play once.

**8.3** Without either flag, repeat at L if 0 ≤ L < F, otherwise at 0.

**8.4** Keep the timer values from section 7 (SPEC.md 1.7). Omit a
target, prescaler or count only if it matches the kept value before the
row on both the first pass and any loop. The loop enters RR with the
final row's values. At RR always retain a change's prescaler and count
(rule 1(d)). Omit whole-table cuts on starts and changes left without
fields or resets.

---

## 9. The three figures of the progress line

The progress line of `ym-to-ymxs` (tools.md 9.4) reports three figures
where each is above 0:

| figure | rises by one |
|---|---|
| `slots this does not read` | for each frame and slot dropped (5.2) |
| `frames a recording kept a square wave off its voice` | for each frame and slot preempted (7.3) |
| `recordings cut at the row the tune repeats to` | for each slot whose recording runs into the repeat row (7.4, step 1) |

The dump marks recording starts only. If the calculated end (7.4,
step 4) falls after repeat and the slot is off there, step 3 stops
the recording and skips the rest of the sample.

---

## 10. Implementations and examples

The [Java](../src/main/java/org/ymxs/ym) and [Go](../go/ym) importers
use a port of Arnaud Carré's ST-Sound LZH code (2.5).

[packed.ym](../src/test/resources/packed.ym) is a 162-byte `-lh5-`
archive for [circus.json](tunes/circus.json). The five import examples
in [tunes](tunes) are `circus`, `digidrum`, `retrigger`, `turrican-2`
and `two-tunes`. `ReadTest` constructs frames, `PackedTest` checks the
unpacked dump and `PipeTest` checks the command pipeline.
