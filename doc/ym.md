# Importing a YM dump

A YM dump is a recording of the sound chip, one set of registers for each
frame. [`ym-to-ymxs`](tools.md#9-ym-to-ymxs) turns it into a
[YMXS](SPEC.md) tune with one row for each frame. This document defines
how.

**Why is an effect missing from my tune?** The dump has it in a slot that
[this importer drops](#5-the-sources), such as a sinus, or a recording
[took the voice](#7-the-effects-of-a-row) of a square wave. The progress
line has [the count of each](#9-the-three-figures-of-the-progress-line).

**Where does the tune loop?** At the loop frame of the dump, or where
[a flag](#8-the-tune) sets it.

---

## 1. Definitions

**1.1** A *dump* has F frames. Its first four bytes are the name of the
format. A field of several bytes has its most significant byte first,
except in the header of an archive (2.5) and in the loop frame of YM3b
(2.6).

| Format | Before the frames | Registers per frame |
|---|---|---|
| YM5! or YM6! | Header, D samples and three strings (2.1) | R0 to R15 |
| YM3! or YM3b | Four format bytes (2.6) | R0 to R13 |

**1.2** A *frame* is the registers for one call of the player. A YM3 dump
has no I/O ports, so R14 and R15 count as 0 there.

**1.3** A frame can have two timer effects, each in a *slot*. The slots
are in bits that the sound chip does not use: the high bits of four
registers, and the two port registers. They have the kind, voice, target,
data, prescaler and count of the effect (4).

**1.4** A dump has D digidrum *samples*. A sample of S bytes becomes S
levels (2.2).

**1.5** A *level* is a volume of 0 to 15.

**1.6** The *repeat row* RR is the first row of the loop (8.2, 8.3). For a
tune that plays once RR is F in the clauses below, and the output has
`"repeat": null`. The flag `-rF` is an error, since row F is outside the
dump (tools.md 9.3).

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
| 22 | 4 | Master clock in Hz (reported if it is not 2,000,000) |
| 26 | 2 | Player call rate H in Hz |
| 28 | 4 | Loop frame L |
| 32 | 2 | Extra byte count E |
| 34 | E | Extra data (skip) |

**2.2 Samples.** The D samples follow the extra data, each as a length S
of 4 bytes and then S bytes. The level is the low four bits of a byte
where attribute bit 2 is set. Otherwise the byte is linear sound with 128
as silence, and the level is the number of these limits that are at most
the byte.

    1, 3, 4, 5, 7, 10, 14, 20, 28, 39, 55, 77, 109, 154, 218

This is the level whose amplitude is nearest to the byte. The amplitude of
level 0 is 0, and that of a level L above it is `255 × 2^((L - 15) / 2)`.

**2.3 Strings.** The name, the author and the comment follow, in ISO
8859-1, each ended by a zero byte (8.1).

**2.4 Frames.** The next 16 × F bytes are the frames. This table has the
offset of register r (0 to 15) of frame f (0 to F - 1), from the first of
these bytes. Bytes after the frames are ignored.

| Attribute bit 0 | Layout | Offset |
|---|---|---|
| Set | One vector per register | r × F + f |
| Clear | One record per frame | 16 × f + r |

**2.5 An archive.** A dump can be packed in an LHA archive. The input is
an archive where it has at least 22 bytes, byte 0 is not 0, bytes 2 to 4
are `-lh` and byte 6 is `-`. Only its first member is read. The header of
that member is of level 0, with these fields.

| Bytes | Field |
|---|---|
| 0 | Header size Hdr |
| 1 | Sum of bytes 2 through Hdr + 1 modulo 256 |
| 2 to 6 | Method |
| 7 to 10 | Packed size, least significant byte first |
| 11 to 14 | Unpacked size, least significant byte first, at most 67,108,864 |
| 20 | Level, 0 |
| 21 | Length N of the name |
| 22 + N and 23 + N | CRC-16 of the unpacked data, least significant byte first |

The CRC-16 has the polynomial `0xA001` and the start value 0. A header with
22 + N > Hdr is without this field, and the data is not checked.

The data starts at Hdr + 2, and unpacks to the number of bytes in the
header. Two methods are supported.

- `-lh0-` is the bytes as they are. A number of bytes above the rest of
  the input is an error (3.1).
- `-lh5-` has a dictionary of 8,192 bytes and matches of 3 to 256 bytes.
  Each Huffman block starts with a 16-bit count of its codes and three
  tables of code lengths, of 19, 510 and 14 symbols. A count of 0 is an
  error (3.1). The codes of a table fill the 16-bit code space exactly, or
  all its lengths are 0 (3.1).

**2.6 YM3** has only registers. After the four bytes of the format, F
bytes are for R0, F for R1, and so on up to R13, each in frame order. A
`YM3b` dump has the loop frame L in its last 4 bytes, least significant
byte first. F is the number of bytes between them divided by 14. A
remainder or an F of 0 is an error (3).

The name and the author are empty, D is 0, H is 50 and the master clock is
2,000,000 Hz. For `YM3!` L is 0. Both slots are off, since R14 and R15 are
0 (4.2).

---

## 3. What is an error of a dump

The first error is reported, and the tool exits with 1 and an empty output
(tools.md 4.1). An archive is unpacked first (2.5, 3.1), and then the
format is checked. In a YM3 dump the size of the frames comes next (2.6),
and then F. In a YM5 or YM6 dump the fields of the header come next, in
the order of their offsets, and then the samples and the strings. F, H and
the size of the frames come last, in that order.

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

**3.1 Archive errors.** `<reason>` is one of these.

| Reason | Condition |
|---|---|
| `LHA header extends beyond the file` | Hdr + 2 exceeds file length |
| `LHA header level N; YM archives use level 0` | Byte 20 is N ≠ 0 |
| `LHA header checksum mismatch` | Incorrect sum (2.5) |
| `LHA member is truncated` | Packed size negative or larger than remaining input, stored member's unpacked size exceeds remaining input, or an `-lh5-` member ends in a code table or before its unpacked size |
| `LHA code table is damaged` | A code-length table of an `-lh5-` member with more symbols than 2.5 allows, a length above 16 or codes that do not fill the code space, or a block with a count of 0 |
| `LHA member has a wrong CRC` | The CRC-16 of the unpacked data differs from that of the header (2.5) |
| `LHA member claims a negative size` | Negative unpacked size |
| `LHA member unpacks to N bytes, and a dump has at most 67108864` | Unpacked size N above 67,108,864 |
| `unsupported LHA method <method>` | Method other than `-lh0-` or `-lh5-`, decoded as the format in 3 |

---

## 4. The slots

**4.1** Each frame has these fields for its two slots.

| slot | code | prescaler | count | timer |
|---|---|---|---|---|
| 0 | R1, bits 7 to 4 | R6, bits 7 to 5 | R14 | A |
| 1 | R3, bits 7 to 4 | R8, bits 7 to 5 | R15 | D |

**4.2** The code is the high four bits of its register. The low four are
part of a tone period. A slot is off where its voice, its prescaler or its
count is 0. Otherwise its fields have these meanings.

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

**5.1** Each combination of a kind and a data value N is one source. For a
square wave and a buzzer N is the low four bits of the data, and for a
recording all five. The sources are numbered in the order in which they
first start, slot 0 before slot 1 in one frame (SPEC.md 1.9).

| kind, data N | name | values | repeat |
|---|---|---|---|
| a square wave | `square N` | N, 0 | row 0 |
| a buzzer | `buzzer N` | N | row 0 |
| a recording | `recording N` | the levels of sample N in order (2.2), then 13 | plays once |

Note: the 13 at the end leaves the volume near the middle of its range, so
the step to the next value is small. Linear sound has 128 as silence,
which is level 13, so a sample that ends there has no step to the 13.

**5.2 Dropped slots.** Two kinds of slot are dropped: a sinus, which this
importer does not support, and a recording whose sample is missing from
the dump, N ≥ D. The slot counts as off in that frame, and is counted
once, as unsupported or as missing (9).

---

## 6. The registers of a row

**6.1** The value of a register is the low bits of its byte in the frame.
R13 has one special value: 255 means that the frame does not write it.

| Registers | Bits |
|---|---|
| R0, R2, R4, R11, R12 | 8 |
| R1, R3, R5, R13 | 4 |
| R6, R8, R9, R10 | 5 |
| R7 | 6 |

**6.2** While a recording runs on voice v, the tone and the noise of that
voice are muted: bits v and v + 3 of R7 are set (0 and 3 for A, 1 and 4
for B, 2 and 5 for C). This comes after the effects of the frame are known
(7.5).

**6.3** A register is *owned* while a square wave or a recording runs on
it.

**6.4** A row sets a register of R0 to R12 only where its value is new.
The importer therefore keeps the last value that a row set in each. It
forgets all of them before frame 0 and before the repeat row, and that of
an owned register while the register is owned. A row leaves out an owned
register and a silent period (6.6). Every other register is set on row 0,
on the repeat row, and on the row where an effect releases it.

**6.5** A row sets R13 in every frame that writes it, also to the same
shape (6.1).

**6.6** A row leaves out the tone period of a voice whose tone is silent,
and R6 where the noise is silent (SPEC.md 6, rule 5). This is decided for
each frame, after 6.2.

- The tone of voice v is silent where bit v of R7 is set, or where the
  volume is 0 and its register is not owned.
- The noise is silent where, for all three voices, bit v + 3 of R7 is set
  or the volume is 0 in the same way.

Row 0 and the repeat row leave these periods out too. The row in which the
tone or the noise is heard again sets the period, where it differs from
the value kept (6.4).

**Is that audible?** The timing is that of the dump, and for a master clock
of 2,000,000 Hz (2.1) the pitch is too. The tone generator of the chip goes
on in the silence at the old period, so the wave can continue at another
phase after it. Two voices that play the same note can then sound different
together. The same is true of two starts of one tune, because the
generators also go on between tunes.

---

## 7. The effects of a row

A dump has the settings of the two slots in every frame, and YMXS only the
operations that change them. This section turns one into the other. The
frames f are processed in order, from 0 to F - 1, and the importer follows
each slot separately. Before frame 0 both slots are off, with prescaler 4
and count 0. They have no source, no end of a recording, and no kind or
target of a last start.

**7.1 Repeat row.** At f = RR the importer forgets the register values
(6.4) and the kind and target of the last start. It notes whether each
slot is running, for 7.6.

**7.2 Slots.** Both slots are decoded (4). Dropped slots are turned off
first (5.2). The sources of recordings come next.

**7.3 Two effects on one register.** A recording and a square wave cannot
play on one voice. The recording wins. Slot 0 is checked before slot 1,
each against the other as it is by then. A square wave is left out of this
frame in two cases.

1. The other slot starts a recording on this voice.
2. The other slot is off, its previous recording on this voice
   has yet to end (f < end) and f ≠ RR.

Such a slot counts as off, and as one preemption (9). For any other square
wave or buzzer the source is found at this point. A new effect on the other
slot ends the recording that ran there.

Where both slots then have the same target, slot 1 plays. Slot 0 counts as
off, and a recording that ran there ends. A recording that starts ends the
one that the other slot runs on its voice.

**7.4 Operation.** The first slot, and then the second, has its operation
in these steps.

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

**Start rules.** A start is a `Start` that is not deferred, with its
target, source, prescaler and count, the identity in every part (SPEC.md
3.6.3) and the whole table (SPEC.md 3.7.1).

- Set `timerReset` at RR, if previously off or if the previous
  recording reached or passed its end frame.
- Set `placeReset` unless f ≠ RR and this and the last start are
  squares on the same target.

The importer then notes that the slot runs, with its source and the kind
and target of this start. A recording ends at f plus its duration in
frames, which follows from the length of its source, the prescaler, the
count and H (SPEC.md 6.4).

**7.5 Ownership.** The registers of the effects that run after 7.4 are
owned (6.3), and the voices with a recording are muted (6.2).

**7.6 After the last frame.** Step 3 of 7.4 writes a `Stop` on the repeat
row for every slot that is off there. That `Stop` is removed where the
slot was off already on both ways into the row: before RR and after the
last frame, with RR < F. Where the slot still runs a recording with
end > F, the `Stop` cuts it, and this counts as a cut at repeat (9).

---

## 8. The tune

**8.1** The tune has F rows. Row f has the registers (6) and operations
(7) of frame f. The other fields come from the header.

| Tune | Dump |
|---|---|
| Title | The name |
| Composer | The author |
| Comments | The comment, with a line feed for each CR LF pair and for any other CR |
| Writer | `ym-to-ymxs` |
| Rate | H |

**8.2** With `-rROW` the tune repeats at ROW, 0 ≤ ROW < F, and with `-r`
it plays once. Another ROW, or a second of these flags, is an error
(tools.md 9.2, 9.3).

**8.3** Without either flag the tune repeats at L where L < F. Otherwise
it repeats at 0, and the progress line has L (tools.md 9.4).

**8.4** An operation leaves out a target, prescaler or count that its
timer keeps already (SPEC.md 1.7). The value must be the same on the first
pass and in the loop, where the repeat row follows the last row. A change
on the repeat row always has its prescaler and count (rule 1(d)). A start
leaves out a cut of the whole table. A change without any field or reset
left is dropped.

---

## 9. The three figures of the progress line

The progress line of `ym-to-ymxs` has each of these counts that is above 0
(tools.md 9.4).

| figure | Count |
|---|---|
| `slots this does not read` | Each dropped slot per frame, unsupported or missing (5.2) |
| `frames a recording kept a square wave off its voice` | Each preempted slot per frame (7.3) |
| `recordings cut at the row the tune repeats to` | Each off slot at RR with a recording that ends after RR (7.4 step 1), or after F (7.6) |

A program that calls the importer has the unsupported and the missing
slots as two counts.

**Why is a recording cut at the repeat?** A dump marks only the start of a
recording. The importer calculates its end. Where the repeat row comes
before that end, the `Stop` of step 3 in 7.4 ends the recording there, and
the rest of the sample is left out.

---

## 10. Implementations and examples

The [Java](../src/main/java/org/ymxs/ym) and [Go](../go/ym) importers
use a port of Arnaud Carré's ST-Sound LZH code (2.5).

[packed.ym](../src/test/resources/packed.ym) is a 162-byte `-lh5-`
archive for [circus.json](tunes/circus.json). The five import examples
in [tunes](tunes) are `circus`, `digidrum`, `retrigger`, `turrican-2`
and `two-tunes`. `ReadTest` constructs frames, `PackedTest` checks the
unpacked dump and `PipeTest` checks the command pipeline.
