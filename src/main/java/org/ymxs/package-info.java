/**
 * The structure of a tune for the YM2149 and the MC68901 of an Atari ST, and
 * the functions on it. doc/SPEC.md defines what a player does with a tune.
 *
 * <p>{@link org.ymxs.YMXS} has the types.
 *
 * <pre>
 * Multi           several tunes
 * Tune            title, rate, sources, transformations and a Table of Rows
 * Table           rows, and an optional repeat row
 * Row             registers, and an Operation for each timer
 * Operation       Start, Change or Stop
 * Start           the number of a source, a Target and a Change
 * Change          prescaler, count, mapping, Cut and two resets
 * Source          a name, and rows of one, two or three values
 * Cut             the first and last row of a source that an effect plays
 * Target          the registers that a tick writes
 * Transformation  a lookup table for the values of a source
 * </pre>
 *
 * <p>The other classes work on these types.
 *
 * <ul>
 * <li>{@link org.ymxs.Tunes} reads values from a tune, and builds one.
 * <li>{@link org.ymxs.Check} finds the errors and the warnings of a tune.
 * <li>{@link org.ymxs.Text} reads and writes JSON.
 * <li>{@link org.ymxs.Csv} reads and writes CSV.
 * <li>{@link org.ymxs.Chip} has the figures of the two chips.
 * </ul>
 */
package org.ymxs;
