package com.rokidstarter.hello;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

final class MoveSpeech {
    private static final String[] LETTERS = {
            "a|ay|alpha", "b|be|bee|bravo", "c|see|sea|charlie", "d|dee|delta",
            "e|ee|echo", "f|eff|foxtrot", "g|gee|golf", "h|aitch|hotel"
    };
    private static final String[] NUMBERS = {
            "1|one|won", "2|two|too", "3|three", "4|four|for", "5|five",
            "6|six", "7|seven", "8|eight|ate"
    };
    private static final String LETTER = "(" + String.join("|", LETTERS) + ")";
    private static final String NUMBER = "(" + String.join("|", NUMBERS) + ")";
    private static final Pattern COORDINATE = Pattern.compile(
            "(?:" + LETTER + "\\s*" + NUMBER + "|" + NUMBER + "\\s*" + LETTER + ")(?![a-z0-9])");
    private static final Pattern SEPARATOR = Pattern.compile("\\s+(?:to |then |and )?");
    private static final Pattern SPOKEN_TO_SEPARATOR = Pattern.compile("\\s+(?:to |then |and |2 )?");

    static List<Integer> parse(String transcript) {
        List<Integer> squares = coordinates(clean(transcript).replaceFirst("^move (?:from )?", ""));
        return squares.size() >= 2 ? squares : List.of();
    }

    private static String clean(String transcript) {
        return transcript.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ")
                .trim().replaceAll("\\s+", " ");
    }

    private static List<Integer> coordinates(String text) {
        List<Integer> squares = parse(text, SEPARATOR);
        return squares.isEmpty() ? parse(text, SPOKEN_TO_SEPARATOR) : squares;
    }

    private static List<Integer> parse(String text, Pattern separatorPattern) {
        List<Integer> squares = new ArrayList<>();
        var coordinate = COORDINATE.matcher(text);
        var separator = separatorPattern.matcher(text);
        int offset = 0;
        while (offset < text.length()) {
            coordinate.region(offset, text.length());
            if (!coordinate.lookingAt()) {
                return List.of();
            }
            boolean letterFirst = coordinate.group(1) != null;
            int column = indexOf(LETTERS, coordinate.group(letterFirst ? 1 : 4));
            int rank = indexOf(NUMBERS, coordinate.group(letterFirst ? 2 : 3)) + 1;
            squares.add((8 - rank) * 8 + column);
            offset = coordinate.end();
            if (offset < text.length()) {
                separator.region(offset, text.length());
                if (!separator.lookingAt() || separator.end() == text.length()) {
                    return List.of();
                }
                offset = separator.end();
            }
        }
        return squares;
    }

    static final class Command {
        private int source = -1;

        int source() {
            return source;
        }

        List<Integer> accept(List<String> alternatives) {
            for (String transcript : alternatives) {
                List<Integer> path = parse(transcript);
                if (!path.isEmpty()) {
                    return path;
                }
            }
            for (String transcript : alternatives) {
                String text = clean(transcript);
                String fragment = text.replaceFirst("^(?:move (?:from )?|from |to |then |and )", "")
                        .replaceFirst(" (?:to|then|and)$", "");
                List<Integer> squares = coordinates(fragment);
                if (squares.size() != 1) {
                    continue;
                }
                int square = squares.get(0);
                if (source >= 0 && !text.startsWith("move ") && !text.startsWith("from ")) {
                    return List.of(source, square);
                }
                source = square;
                break;
            }
            return List.of();
        }
    }

    private static int indexOf(String[] options, String word) {
        for (int i = 0; i < options.length; i++) {
            if (word.matches(options[i])) {
                return i;
            }
        }
        throw new IllegalArgumentException(word);
    }
}
