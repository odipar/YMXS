/**
 * Tune data for the Atari ST's YM2149 and MC68901. {@link org.ymxs.YMXS}
 * defines the records; doc/SPEC.md defines playback and validation.
 *
 * <p>A frame reads a tune row and applies its register writes and timer
 * operations. A tick reads a source row, passes each value through the
 * part of its register, then writes through its target. Transformation
 * lookups are optional: a timer keeps the identity, part 0, for every
 * register until a mapping sets another part.
 *
 * <pre>
 * Multi          tunes selected by the host
 * Tune           metadata, frame rate, sources, transformations, a Table of Rows
 * Table          rows and an optional repeat row
 * Row            register writes and timer operations
 * Operation      Start, Change or Stop
 * Start          a source number, 0 for copy from frame, and a Target
 * Source         a name and rows of one, two or three values
 * Change         a prescaler, a count, a part a register and a Cut
 * Cut            the first and last row of the source an effect reads
 * Target         writes one, two or three mapped values
 * Transformation name and lookup entries
 * </pre>
 *
 * <p>A {@link org.ymxs.YMXS.Start} selects a source of the tune by number
 * and a target, and has a change: a prescaler, a count, a mapping and a
 * cut, each optional, and the two resets. A target or a field the start
 * leaves has the value its timer keeps. A {@link org.ymxs.YMXS.Change}
 * sets the fields it has on the running effect without restarting its
 * source, and as the values the timer keeps; its mapping sets the part of
 * each register it lists. A deferred start retains the values of its row
 * while pending. Volume transformations can scale a sample or fade it
 * while playback continues from the current place.
 *
 * <p>{@link org.ymxs.Tunes} provides constructors and access functions.
 * A tune lists its sources and its transformations, numbered from 1 in
 * list order, and a start and a mapping select them by number.
 *
 * <p>{@link org.ymxs.Check} validates the numbers, the widths of sources,
 * lookup sizes, keys and mapped values. The mapping of a change must fit
 * every start on its timer, including starts before and after it, and the
 * cut of a change every source a start on its timer runs. Writer-rule
 * warnings are checked separately from errors of the structure.
 *
 * <p>JSON, CSV and player binary layouts encode the same structure. A
 * mapping is a part number a register in both forms, 0 the identity and n
 * transformation n of the tune's list. The records contain data;
 * functions outside them perform validation and conversion using
 * exhaustive pattern matching.
 */
package org.ymxs;
