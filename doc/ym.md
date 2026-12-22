# Importing a YM dump

[`ym-to-ymxs`](tools.md#9-ym-to-ymxs) maps each frame to one
[YMXS](SPEC.md) row. For missing effects check [slot decoding](#4-the-slots)
and [preemption](#7-the-effects-of-a-row). See [repeat options](#8-the-tune)
for loops. The original dump measurements used these rules.

---

## 1. Definitions

**1.1** A *dump* has F frames. Its first four bytes identify the
format. Read multibyte fields most significant byte first except
in archive headers (2.5).

| Format | Before the frames | Registers per frame |
|---|---|---|
| YM5! or YM6! | Header, D samples and three strings (2.1) | R0 to R15 |
| YM3! or YM3b | Four format bytes (2.6) | R0 to R13 |

**1.2** A *frame* represents one player call. For YM3 set I/O
ports R14 and R15 to 0.

**1.3** Two effect *slots* use four registers' high bits and both
ports for kind, voice, target, data, prescaler and count (4).

**1.4** Each of D digidrum *samples* has S bytes, one level per byte.

**1.5** A *level* ranges from 0 to 15.

**1.6** The *repeat row* RR starts the loop (8.2, 8.3). For play
once use RR = F during frame processing and emit `"repeat": null`.
An explicit numeric F is outside the dump (tools.md 9.3).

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

**2.2 Samples.** After extra data read D samples, each a 4-byte
length S and S bytes. For each level use the low four bits if
attribute bit 2 is set, otherwise the high four.

**2.3 Strings.** Read zero-terminated ISO 8859-1 name, author and
comment in order (8.1).

**2.4 Frames.** Next read 16 × F bytes. For frame f (0 to F - 1)
and register r (0 to 15) use offsets from the first frame data
byte. Ignore trailing bytes.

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
  code-length tables of 19, 510 and 14 symbols. The codes of a table
  fill the 16-bit code space exactly, or all lengths are 0 (3.1).

**2.6 YM3.** Exclude the four-byte signature and, for `YM3b`,
the final 4 bytes encoding L. Divide remaining bytes by 14 for F.
Reject zero frames or a remainder (3). Read fourteen F-byte
vectors, one per register in frame order 0 to F - 1.

Use empty name and author, D = 0 and H = 50. For `YM3!` set L = 0.
Zero ports R14 and R15 disable both slots (4.2).

---

## 3. What is an error of a dump

Report the first error on standard error. Exit 1 with empty standard
output (tools.md 4.1). Unpack first (2.5, 3.1), then check format.
For YM3 check only frame data (2.6), then F. For YM5 and YM6 read header
fields in offset order, then samples and strings. Check F, H and
frame size last, in that order.

| Report | Condition |
|---|---|
| `not a YM3!, YM3b, YM5! or YM6! dump: it opens with "XXXX"` | Unknown format. Decode bytes 0 to 3 as ASCII, replacing each byte above 127 with U+FFFD. |
| `the frames of a YM3! dump are B bytes, and a frame is 14 bytes` | Frame data length B is zero or indivisible by 14. For `YM3b` use that signature in the message and exclude the final 4 bytes from B. |
| `the check string after YM5! is not there` | Bytes 4 to 11 differ from `LeOnArD!`. For `YM6!` use that signature in the message. |
| `a header field declares B bytes and L are left` | L < B. Read 4 bytes at offset 0, 8 at offset 4 and all other fields and sample lengths in 2-byte units (B = 2). |
| `the extra data declares E bytes and L are left` | L < E |
| `digidrum N declares S bytes and the file is shorter than that` | Sample N (from 0) exceeds remaining bytes |
| `a header string with no zero after it` | Unterminated string |
| `a frame count of F` | F is 0 or above 1,048,576, the most rows of a tune (SPEC.md 1.4) |
| `a player frequency of H Hz` | H is 0 |
| `the frames declares B bytes and L are left` | B = 16 × F exceeds L bytes left |
| `this is an archive with a dump inside, and it does not unpack: <reason>` | Archive error (3.1) |

**3.1 Archive errors.** Substitute the reason below for `<reason>`.

| Reason | Condition |
|---|---|
| `LHA header extends beyond the file` | Hdr + 2 exceeds file length |
| `LHA header level N; YM archives use level 0` | Byte 20 is N ≠ 0 |
| `LHA header checksum mismatch` | Incorrect sum (2.5) |
| `LHA member is truncated` | Packed size negative or larger than remaining input, stored member's unpacked size exceeds remaining input, or the codes of an `-lh5-` member end before its unpacked size |
| `LHA code table is damaged` | A code-length table of an `-lh5-` member with more symbols than 2.5 allows, a length above 16 or codes that do not fill the code space |
| `LHA member claims a negative size` | Negative unpacked size |
| `unsupported LHA method <method>` | Method other than `-lh0-` or `-lh5-` |

---

## 4. The slots

**4.1** Read these fields from each frame.

| slot | code | prescaler | count | timer |
|---|---|---|---|---|
| 0 | R1, bits 7 to 4 | R6, bits 7 to 5 | R14 | A |
| 1 | R3, bits 7 to 4 | R8, bits 7 to 5 | R15 | D |

**4.2** Mask off the code byte's low four bits for slot decoding
only. A zero voice selector, prescaler selector or count disables
the slot. Otherwise decode in table order.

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

**5.1** Identify sources by kind and data N. Clear data bit 4 for
squares and buzzers. Keep all five bits for recordings. Create each
source once, on first active use. Number by first start (slot 0
before 1 on a tie) and select by number (SPEC.md 1.9).

| kind, data N | name | values | repeat |
|---|---|---|---|
| a square wave | `square N` | N, 0 | row 0 |
| a buzzer | `buzzer N` | N | row 0 |
| a recording | `recording N` | the levels of sample N in order (2.2), then 13 | plays once |

Note: The final 13 leaves the volume near mid-scale to limit the
change on release.

**5.2 Dropped slots.** Turn off sinus slots and recordings with
N ≥ D for this frame. Count each dropped slot once, a sinus as
unsupported and a recording as missing (9).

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

**6.2** After resolving effects (7.5) mute tone and noise on each
recording voice v. Set R7 bits v and v + 3 (0 and 3 for A, 1 and
4 for B, 2 and 5 for C).

**6.3** A register is *owned* while a square wave or recording
runs on it.

**6.4** Track the last value set for R0 to R12. Clear history before
frame 0 and before repeat-row writes. For owned registers forget
the value and skip the write. Otherwise write and remember new or
missing values. This writes every unowned register initially, at
repeat and on release.

**6.5** Write R13 whenever specified (6.1).

---

## 7. The effects of a row

Process frames f from 0 to F - 1. Track each slot separately.
Initially both are off, prescaler 4, count 0. Start with no source,
recording end, last start kind or target. Initially mark both slots
off for the repeat check (7.6).

**7.1 Repeat row.** At f = RR clear register history (6.4) and last
start kind and target. Record whether each slot is running.

**7.2 Slots.** Decode both slots (4). Resolve recording sources
first, disabling dropped recordings (5.2).

**7.3 Square wave preemption.** Process slots 0 then 1. Skip inactive
slots and recordings. Use the other slot as updated so far.
Suppress a square wave for this frame in either case below.

1. The other slot starts a recording on this voice.
2. The other slot is off, its previous recording on this voice
   has yet to end (f < end) and f ≠ RR.

Turn off each suppressed square and count one preemption (9).
For all other active slots except recordings resolve the source
and turn off dropped slots (5.2) before processing the next slot.
An active replacement on the other slot cancels its old recording.

**7.4 Operation.** Process timers in slot order 0 then 1.

1. For an off slot at RR before its recording ends count one cut
   at repeat (9).
2. For an off slot before recording end with f ≠ RR continue the
   recording unchanged.
3. Otherwise for an off slot issue `Stop` if previously running or
   f = RR. Mark the slot off.
4. For an active slot start at RR, on every recording or when kind,
   target or source differs from the running effect.
5. Without a start, if active and prescaler or count changed, issue
   `Change` with both values and both resets clear.
6. For active slots remember prescaler and count.

**Start rules.** Issue an immediate `Start` with target, source,
prescaler, count, identity mapping (SPEC.md 3.6.3) and whole table
(SPEC.md 3.7.1).

- Set `timerReset` at RR, if previously off or if the previous
  recording reached or passed its end frame.
- Set `placeReset` unless f ≠ RR and this and the last start are
  squares on the same target.

Save running slot, source and last start kind and target. Recording
end is f plus the duration in frames from source length, prescaler,
count and H (SPEC.md 6.4).

**7.5 Ownership.** Apply 6.3 to running effects after 7.4 and mute
recording voices per 6.2.

**7.6 After the last frame** remove a slot's `Stop` at RR only if
RR < F and the slot was off both on reaching RR and after the
last frame.

---

## 8. The tune

**8.1** Copy name and author unchanged to title and composer. Copy
the comment to comments, writing a line feed for each CR LF pair and
for each other CR. Set writer to `ym-to-ymxs` and rate to H. Emit F
rows. Row f combines the registers (6) and operations (7) for frame f.

**8.2** With `-rROW` repeat at ROW, 0 ≤ ROW < F, and with `-r` play
once. Any other ROW and a second option are errors (tools.md 9.2,
9.3).

**8.3** Without either flag, repeat at L if L < F, otherwise at 0. The
progress line then has L (tools.md 9.4).

**8.4** Keep timer values from section 7 (SPEC.md 1.7). Omit target,
prescaler or count only if unchanged on both first pass and loop.
The loop enters RR with the final row's values. At RR retain both
rate fields on changes (rule 1(d)). Omit whole-table cuts on starts.
Drop changes left without fields or resets.

---

## 9. The three figures of the progress line

Report counts above 0 only (`ym-to-ymxs`, tools.md 9.4).

| figure | Count |
|---|---|
| `slots this does not read` | Each dropped slot per frame, unsupported or missing (5.2) |
| `frames a recording kept a square wave off its voice` | Each preempted slot per frame (7.3) |
| `recordings cut at the row the tune repeats to` | Each off slot at RR with recording end > RR (7.4 step 1) |

A caller of the importer reads unsupported and missing slots as two
counts.

The dump marks only recording starts. At repeat, step 3 of 7.4
stops such recordings before their calculated end (step 4),
skipping the remaining sample.

---

## 10. Implementations and examples

The [Java](../src/main/java/org/ymxs/ym) and [Go](../go/ym) importers
use a port of Arnaud Carré's ST-Sound LZH code (2.5).

[packed.ym](../src/test/resources/packed.ym) is a 162-byte `-lh5-`
archive for [circus.json](tunes/circus.json). The five import examples
in [tunes](tunes) are `circus`, `digidrum`, `retrigger`, `turrican-2`
and `two-tunes`. `ReadTest` constructs frames, `PackedTest` checks the
unpacked dump and `PipeTest` checks the command pipeline.
