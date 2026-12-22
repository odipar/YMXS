/**
 * Imports a YM register dump, YM3!, YM3b, YM5! or YM6!, as a tune. doc/ym.md
 * defines the conversion.
 *
 * <p>{@link org.ymxs.ym.Lha} unpacks the archive, {@link org.ymxs.ym.Dump}
 * reads the dump, {@link org.ymxs.ym.Slot} reads the effects of a frame, and
 * {@link org.ymxs.ym.Read} makes the tune. {@link org.ymxs.ym.Main} is the
 * tool.
 */
package org.ymxs.ym;
