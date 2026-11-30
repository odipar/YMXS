/**
 * Imports YM3!/YM3b/YM5!/YM6! register dumps into YMXS tunes.
 *
 * <p>Frame register values become tune rows. Effect slots become
 * starts, changes of the prescaler and the count, and stops; distinct slot
 * sounds become sources, in the order the rows first start them. Each
 * imported start selects its source by number and sets its target and
 * every field but the mapping, so the timer keeps the identity for every
 * register, and the import introduces no transformations.
 *
 * <p>doc/ym.md defines the conversion and archive handling. This
 * package is separate from the tune data structure and provides the
 * dump data used by its measurements and tests.
 */
package org.ymxs.ym;
