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

**1.2** A *frame* represents one call of the dump's player. The
sixteen bytes of a YM5 or YM6 frame include two effect counts in
the I/O ports R14 and R15 (section 4). For a fourteen-byte YM3 frame,
use 0 for both ports.

**1.3** A *slot* is one of two fields of a frame, in the high bits of
four registers and the two I/O ports (section 4), *on* or *off* in a
frame; a slot that is on has a kind, a voice, a target, a data value, a
prescaler and a count.

**1.4** A *sample* is one of the D digidrum samples, S bytes of one level
each.

**1.5** A *level* is 0 to 15.

**1.6** The *repeat row* RR is the row the tune repeats to (8.2); for a
tune that plays once RR is F, past the last row.

---

## 2. The layout of a dump

**2.1 The header.**

| offset | bytes | value |
|---|---|---|
| 0 | 4 | `YM5!` or `YM6!` |
| 4 | 8 | `LeOnArD!` |
| 12 | 4 | F, the frame count |
| 16 | 4 | the attributes: bit 0 marks frames laid out one register at a time (2.4), and bit 2 marks samples of one level a byte (2.2); a reader skips the other bits |
| 20 | 2 | D, the sample count |
| 22 | 4 | the master clock, which a reader skips |
| 26 | 2 | H, the frequency the dump's player was called at, in Hz |
| 28 | 4 | L, the loop frame |
| 32 | 2 | E, the byte count of the extra data |
| 34 | E | the extra data, which a reader skips |

**2.2 The samples** follow the extra data: for each of the D samples in
order, 4 bytes S then S bytes. With attribute bit 2 set, a byte is one
level, its low four bits; otherwise its high four bits are the level and its
low four are skipped.

**2.3 The strings** follow the samples: the name, the author and the
comment, each bytes ended by a zero byte, decoded as ISO 8859-1. The
comment's text is dropped; its zero byte is required as the others' are.

**2.4 The frames** follow the strings, 16 times F bytes: with attribute bit
0 set, sixteen vectors of F bytes, vector r being register r of frames 0 to
F - 1; otherwise F records of sixteen bytes, byte r of record f being
register r of frame f. Bytes after the frames are skipped.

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

An error ends `ym-to-ymxs` with exit 1 and an empty output, reported by the
line below (tools.md 4.1). The errors are found in this order, the first
found reported: an archive that fails to unpack (2.5); the fields of 2.1 in
offset order, the samples (2.2) and the strings (2.3), each where the input
ends inside it; F and H, after the strings; the frames (2.4). For a YM3 dump
the frames (2.6) are the one error after the format.

| line | where |
|---|---|
| `not a YM3!, YM3b, YM5! or YM6! dump: it opens with "XXXX"` | bytes 0 to 3 are none of the four, XXXX those bytes as ASCII characters, a byte above 127 as U+FFFD |
| `the frames of a YM3! dump are B bytes, and a frame is 14 bytes` | the bytes of a YM3 dump after byte 3, less the 4 of `YM3b`, are 0 or leave a remainder on 14, B being those bytes; `YM3b` in place of `YM3!` for that format |
| `the check string after YM5! is not there` | bytes 4 to 11 are not `LeOnArD!`; `YM6!` in place of `YM5!` for that format |
| `a header field declares B bytes and L are left` | the input ends inside a header field: B is 4 for the field at offset 0, 8 for the field at offset 4, and 2 for every other field of 2.1 and for the size field of a sample (2.2), each of which is read two bytes at a time; L is the bytes left before the end of the input |
| `the extra data declares E bytes and L are left` | the input ends inside the extra data |
| `digidrum N declares S bytes and the file is shorter than that` | sample N, numbered from 0, declares more bytes than are left |
| `a header string with no zero after it` | the input ends inside one of the three strings |
| `a frame count of F` | F is 0 or above 2,147,483,647 |
| `a player frequency of H Hz` | H is 0 |
| `the frames declares B bytes and L are left` | B, 16 times F, is above the L bytes left |
| `this is an archive with a dump inside, and it does not unpack: <reason>` | the input is an archive (2.5), and the reason is one of 3.1 |

**3.1 The reasons an archive fails to unpack:** `LHA header extends beyond
the file`, the header size plus 2 above the input's length; `LHA header
level N; YM archives use level 0`, byte 20 being N; `LHA header checksum
mismatch`; `LHA member is truncated`, the packed size below 0 or above the
bytes after the header, or for a stored member the unpacked size above
them; `LHA member claims a negative size`; `unsupported LHA method
<method>`, other than `-lh0-` and `-lh5-`.

---

## 4. The slots

**4.1** Each slot is in three registers of the frame and runs on one
timer:

| slot | code | prescaler | count | timer |
|---|---|---|---|---|
| 0 | R1, bits 7 to 4 | R6, bits 7 to 5 | R14 | A |
| 1 | R3, bits 7 to 4 | R8, bits 7 to 5 | R15 | D |

**4.2** A slot is read as follows, the *code* being the code register's
byte with its low four bits cleared:

1. The voice is bits 5 and 4 of the code: 0 marks the slot off; 1, 2 and
   3 are voices A, B and C, voice number v 0, 1 and 2.
2. The prescaler is the top three bits of the prescaler register: 1 to 7
   are 4, 10, 16, 50, 64, 100 and 200; 0 marks the slot off.
3. The count is the count register's byte, 1 to 255; 0 marks the slot
   off.
4. The kind, in a YM6! dump, is bits 7 and 6 of the code: 0 a square
   wave, 1 a recording, 2 a sinus, 3 a buzzer. In a YM5! dump slot 0 is
   a square wave and slot 1 a recording.
5. The target is `setR13` for a buzzer, else `setR8`, `setR9` or
   `setR10` for voice A, B or C.
6. The data value is the low five bits of the voice's volume register.

---

## 5. The sources

**5.1** A source is identified by a kind and a data value, the slot's
data value with bit 4 cleared for a square wave or a buzzer and all five
bits for a recording; it is built at the first frame a slot of that kind
and value is on, and every later such slot starts the same source. The
tune lists its sources in the order of the frames that first start them,
and a start selects one by number (SPEC.md 1.9).

| kind, data N | name | values | repeat |
|---|---|---|---|
| a square wave | `square N` | N, 0 | row 0 |
| a buzzer | `buzzer N` | N | row 0 |
| a recording | `recording N` | the levels of sample N in order (2.2), then 13 | plays once |

Note: the closing 13 of a recording leaves the volume register at mid-scale,
so the step to the value the row sets it back to is small.

**5.2 A slot that is dropped.** A sinus slot, and a recording slot whose
data value is D or above, are skipped: the slot is off for the frame, and
the figure of dropped slots (section 9) rises by one.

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

**8.1** The title is the dump's name, the composer its author, the
writer `ym-to-ymxs`, the rate H; F rows, row f the registers of section
6 and the operations of section 7 for frame f.

**8.2** With `-r` the tune plays once; with `-rROW` it repeats to row
ROW, unbounded (tools.md 9.3).

**8.3** With both flags absent the tune repeats to row L, the loop frame,
where L is 0 to F - 1, and to row 0 otherwise.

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

The end frame of a recording is reckoned (7.4 step 4): the dump marks the
start of a recording alone, and a recording whose reckoned end is past the
repeat row is stopped at that row (7.4 step 3), the rows of its source after
that point unplayed.

---

## 10. Implementations and examples

The [Java](../src/main/java/org/ymxs/ym) and [Go](../go/ym) importers
use a port of Arnaud Carré's ST-Sound LZH code (2.5).

[packed.ym](../src/test/resources/packed.ym) is a 162-byte `-lh5-`
archive for [circus.json](tunes/circus.json). The five import examples
in [tunes](tunes) are `circus`, `digidrum`, `retrigger`, `turrican-2`
and `two-tunes`. `ReadTest` constructs frames, `PackedTest` checks the
unpacked dump and `PipeTest` checks the command pipeline.
