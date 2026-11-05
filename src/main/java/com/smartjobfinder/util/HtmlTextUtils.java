package com.smartjobfinder.util;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;

import java.util.Arrays;
import java.util.stream.Collectors;

public final class HtmlTextUtils {

    private static final String LINE_ELEMENTS = "br, p, li, div, ul, ol, tr, h1, h2, h3, h4, h5, h6";

    private HtmlTextUtils() {
    }

    public static String toPlainText(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        return toPlainText(Jsoup.parse(html).body());
    }

    /** Keeps line breaks, because section headings such as "Nice to have" depend on them. */
    public static String toPlainText(Element root) {
        Element copy = root.clone();
        copy.select(LINE_ELEMENTS).forEach(element -> element.before(new TextNode("\n")));
        return Arrays.stream(copy.wholeText().split("\n"))
                .map(line -> line.replace('\u00A0', ' ').replaceAll("\\s+", " ").trim())
                .filter(line -> !line.isEmpty())
                .collect(Collectors.joining("\n"));
    }
}
