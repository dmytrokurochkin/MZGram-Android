package org.mzgram.settings.info;

import java.util.ArrayList;

/**
 * A small picture of one place in the app, described by a short line of text.
 * <p>
 * The line is {@code frame|element|element...}. An element is {@code name} or
 * {@code name(option,option=value,...)}. A {@code +} in front of an element or option means it
 * is there only when the setting is on, a {@code -} means only when it is off. Everything with
 * {@code +} or {@code -} is circled, so the reader sees what changes; {@code *} circles a part
 * that is there in both pictures.
 * <p>
 * Example: {@code chat|hdr|in|out(t,k,+e)} is a chat with an incoming and an outgoing message,
 * where the pencil "edited" mark appears only when the setting is on.
 */
final class InfoScene {

    static final int BOTH = 0;
    static final int ON_ONLY = 1;
    static final int OFF_ONLY = -1;

    static final class Part {
        final String name;
        final String value;
        final int when;
        final boolean star;

        Part(String name, String value, int when, boolean star) {
            this.name = name;
            this.value = value;
            this.when = when;
            this.star = star;
        }

        boolean shown(boolean on) {
            return when == BOTH || (when == ON_ONLY) == on;
        }

        boolean marked() {
            return star || when != BOTH;
        }
    }

    static final class Element {
        final Part self;
        final ArrayList<Part> options = new ArrayList<>();
        final boolean bare;

        Element(Part self, boolean bare) {
            this.self = self;
            this.bare = bare;
        }

        String name() {
            return self.name;
        }

        /** The option with this name, or null. */
        Part option(String name) {
            for (Part part : options) {
                if (part.name.equals(name)) {
                    return part;
                }
            }
            return null;
        }

        boolean has(String name, boolean on) {
            Part part = option(name);
            return part != null && part.shown(on);
        }

        boolean marked(String name) {
            Part part = option(name);
            return part != null && part.marked();
        }

        String value(String name, String fallback) {
            Part part = option(name);
            return part == null || part.value == null ? fallback : part.value;
        }

        /** A value that may be different in the two pictures: {@code size=40} and {@code +size=70}. */
        String value(String name, boolean on, String fallback) {
            String result = fallback;
            for (Part part : options) {
                if (part.name.equals(name) && part.shown(on) && part.value != null) {
                    result = part.value;
                }
            }
            return result;
        }

        float number(String name, boolean on, float fallback) {
            try {
                return Float.parseFloat(value(name, on, String.valueOf(fallback)));
            } catch (NumberFormatException e) {
                return fallback;
            }
        }

        boolean valueChanges(String name) {
            for (Part part : options) {
                if (part.name.equals(name) && part.when != BOTH) {
                    return true;
                }
            }
            return false;
        }
    }

    final String frame;
    final ArrayList<Element> elements = new ArrayList<>();

    private InfoScene(String frame) {
        this.frame = frame;
    }

    /** Whether the two pictures differ, so both are worth showing. */
    boolean changes() {
        for (Element element : elements) {
            if (element.self.when != BOTH) {
                return true;
            }
            for (Part part : element.options) {
                if (part.when != BOTH) {
                    return true;
                }
            }
        }
        return false;
    }

    static InfoScene parse(String spec) {
        if (spec == null || spec.isEmpty()) {
            return null;
        }
        String[] chunks = split(spec, '|');
        InfoScene scene = new InfoScene(chunks[0].trim());
        for (int i = 1; i < chunks.length; i++) {
            String chunk = chunks[i].trim();
            if (chunk.isEmpty()) {
                continue;
            }
            int open = chunk.indexOf('(');
            if (open < 0) {
                scene.elements.add(new Element(part(chunk), true));
                continue;
            }
            int close = chunk.lastIndexOf(')');
            Element element = new Element(part(chunk.substring(0, open)), false);
            String inner = chunk.substring(open + 1, close < open ? chunk.length() : close);
            for (String option : split(inner, ',')) {
                option = option.trim();
                if (!option.isEmpty()) {
                    element.options.add(part(option));
                }
            }
            scene.elements.add(element);
        }
        return scene;
    }

    private static Part part(String text) {
        int when = BOTH;
        boolean star = false;
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '+') {
                when = ON_ONLY;
            } else if (c == '-') {
                when = OFF_ONLY;
            } else if (c == '*') {
                star = true;
            } else {
                break;
            }
            i++;
        }
        String body = text.substring(i).trim();
        String value = null;
        int eq = body.indexOf('=');
        if (eq >= 0) {
            value = body.substring(eq + 1).trim();
            body = body.substring(0, eq).trim();
        }
        return new Part(body, value, when, star);
    }

    private static String[] split(String text, char separator) {
        ArrayList<String> parts = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
            } else if (c == separator && depth == 0) {
                parts.add(text.substring(start, i));
                start = i + 1;
            }
        }
        parts.add(text.substring(start));
        return parts.toArray(new String[0]);
    }
}
