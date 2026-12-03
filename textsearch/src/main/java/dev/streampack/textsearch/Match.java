package dev.streampack.textsearch;

/**
 * One line that contains the pattern.
 *
 * @param lineNumber the line number, starting at 1
 * @param byteOffset the offset of the line's first byte in the file, starting at 0
 * @param line the line without its line ending; bytes that are not valid UTF-8 become U+FFFD
 */
public record Match(long lineNumber, long byteOffset, String line) {}
