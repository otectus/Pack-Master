package com.packmaster.common.audit;

import java.util.regex.Pattern;

/**
 * Converts JSON5 text to strict JSON that Gson can parse.
 * Handles: // comments, bare keys, trailing commas.
 */
public final class Json5Preprocessor {

    private static final Pattern TRAILING_COMMA_BRACE = Pattern.compile(",\\s*}");
    private static final Pattern TRAILING_COMMA_BRACKET = Pattern.compile(",\\s*]");
    private static final Pattern BARE_KEY = Pattern.compile("(?m)^(\\s*)([a-zA-Z_][a-zA-Z0-9_]*)\\s*:");

    private Json5Preprocessor() {}

    public static String toStrictJson(String json5) {
        String result = stripLineComments(json5);
        result = BARE_KEY.matcher(result).replaceAll("$1\"$2\":");
        result = TRAILING_COMMA_BRACE.matcher(result).replaceAll("}");
        result = TRAILING_COMMA_BRACKET.matcher(result).replaceAll("]");
        return result;
    }

    private static String stripLineComments(String input) {
        StringBuilder sb = new StringBuilder(input.length());
        boolean inString = false;
        boolean escaped = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (escaped) {
                sb.append(c);
                escaped = false;
                continue;
            }

            if (c == '\\' && inString) {
                sb.append(c);
                escaped = true;
                continue;
            }

            if (c == '"') {
                inString = !inString;
                sb.append(c);
                continue;
            }

            if (!inString && c == '/' && i + 1 < input.length() && input.charAt(i + 1) == '/') {
                int eol = input.indexOf('\n', i);
                if (eol == -1) break;
                i = eol - 1;
                continue;
            }

            sb.append(c);
        }
        return sb.toString();
    }
}
