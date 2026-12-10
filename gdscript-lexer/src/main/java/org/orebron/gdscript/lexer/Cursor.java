package org.orebron.gdscript.lexer;

import java.util.function.IntPredicate;
import java.util.stream.IntStream;

/** Position, line and column bookkeeping; the only place that knows the line-break rules (CRLF, LF, lone CR). */
final class Cursor {
  private static final char NONE = '\0';
  /** Shared one-character texts: operators, digits and line breaks would otherwise cost a String each (issue #15). */
  private static final String[] ASCII = IntStream.range(0, 128).mapToObj(c -> String.valueOf((char) c)).toArray(String[]::new);
  private final String source;
  private int position;
  private int line = 1;
  private int lineStart;

  Cursor(String source) {
    this.source = source;
    // The literal is an invisible U+FEFF: a byte order mark is skipped and does not count as a column.
    if (source.startsWith("﻿")) position = lineStart = 1;
  }

  boolean atEnd() { return position >= source.length(); }
  char peek() { return peek(0); }

  char peek(int ahead) {
    int index = position + ahead;
    return index < source.length() ? source.charAt(index) : NONE;
  }

  // Identifiers may use UAX #31 characters (Godot 4.7 reference, "Identifiers"), some outside the BMP, so they are
  // read by code point rather than by char.
  int codePoint() { return codePoint(0); }

  int codePoint(int ahead) {
    int index = position + ahead;
    return index < source.length() ? source.codePointAt(index) : -1;
  }

  char charAt(int offset) { return source.charAt(offset); }
  boolean startsWith(String text) { return source.startsWith(text, position); }
  boolean startsWithIgnoreCase(String text) { return source.regionMatches(true, position, text, 0, text.length()); }

  // A lone '\r' breaks the line too, matching Sonar's own line split (metrics plan, "Source positions"), even though
  // Godot rejects it in code (verification, lone carriage returns).
  boolean isLineBreak(int ahead) {
    char c = peek(ahead);
    return c == '\n' || c == '\r';
  }

  int lineBreakLength() { return peek() == '\r' && peek(1) == '\n' ? 2 : 1; }

  // Stops at a lone '\r' as well; a comment goes on past it, as in Godot, in GDScriptLexer.comment() (issue #13).
  int restOfLineLength() {
    int end = position;
    while (end < source.length() && source.charAt(end) != '\n' && source.charAt(end) != '\r') end++;
    return end - position;
  }

  void advance(int count) { position += count; }
  void advanceCodePoint() { position += Character.charCount(source.codePointAt(position)); }
  void skipWhile(IntPredicate predicate) { while (!atEnd() && predicate.test(peek())) position++; }

  void newline() {
    position += lineBreakLength();
    line++;
    lineStart = position;
  }

  int position() { return position; }
  int line() { return line; }
  // UTF-16 offsets, which Sonar's newRange expects; the line-length rule counts code points itself (metrics plan).
  int column() { return columnOf(position); }
  int columnOf(int offset) { return offset - lineStart; }
  String text(int start, int end) {
    return end - start == 1 && source.charAt(start) < ASCII.length ? ASCII[source.charAt(start)] : source.substring(start, end);
  }
  LexException error(String message) { return new LexException(message, line, column()); }
}
