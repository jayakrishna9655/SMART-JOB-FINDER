package com.smartjobfinder.integration.gmail;

import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.NodeTraversor;
import org.jsoup.select.NodeVisitor;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class JobCardLines {

    private static final Set<String> BLOCK_TAGS = Set.of(
            "p", "div", "td", "th", "tr", "table", "tbody", "thead", "tfoot",
            "li", "ul", "ol", "h1", "h2", "h3", "h4", "h5", "h6",
            "section", "article", "header", "footer", "center", "br", "hr"
    );

    private JobCardLines() {
    }

    static List<String> of(Element root) {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        NodeTraversor.traverse(new NodeVisitor() {
            @Override
            public void head(Node node, int depth) {
                if (node instanceof TextNode text) {
                    current.append(text.text());
                } else if (node instanceof Element element && BLOCK_TAGS.contains(element.normalName())) {
                    flush(current, lines);
                }
            }

            @Override
            public void tail(Node node, int depth) {
                if (node instanceof Element element && BLOCK_TAGS.contains(element.normalName())) {
                    flush(current, lines);
                }
            }
        }, root);
        flush(current, lines);
        return lines;
    }

    private static void flush(StringBuilder current, List<String> lines) {
        String line = current.toString().replace('\u00A0', ' ').replaceAll("\\s+", " ").trim();
        if (!line.isEmpty()) {
            lines.add(line);
        }
        current.setLength(0);
    }
}
