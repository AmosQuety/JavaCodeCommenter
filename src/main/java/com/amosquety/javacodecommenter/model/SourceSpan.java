package com.amosquety.javacodecommenter.model;

/**
 * A region of a source file, using 1-based lines and columns as reported by the parser.
 *
 * @param beginLine   the first line of the region
 * @param beginColumn the column where the region starts on its first line
 * @param endLine     the last line of the region
 * @param endColumn   the column of the region's last character on its last line
 */
public record SourceSpan(int beginLine, int beginColumn, int endLine, int endColumn) {
}
