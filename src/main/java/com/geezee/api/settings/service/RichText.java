package com.geezee.api.settings.service;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;

/** Keeps headings, paragraphs, lists, emphasis and links. Everything else goes, scripts and event handlers included. */
public final class RichText {
    /** Only used to tell what a link such as /track points to. */
    private static final String SITE = "https://geezeehairs.com";
    private static final Safelist ALLOWED = new Safelist()
            .addTags("p", "br", "h2", "h3", "strong", "b", "em", "i", "u", "ul", "ol", "li", "a")
            .addAttributes("a", "href").addProtocols("a", "href", "http", "https", "mailto", "tel").preserveRelativeLinks(true);

    private RichText() {}

    public static String clean(String html) {
        var typed = Jsoup.parseBodyFragment(html, SITE);
        // Browsers start new lines in a div.
        typed.select("div").tagName("p");
        typed.select("h1").tagName("h2");
        var clean = new Cleaner(ALLOWED).clean(typed);
        clean.outputSettings(new Document.OutputSettings().prettyPrint(false));
        return clean.body().html().trim();
    }

    public static boolean isBlank(String html) { return Jsoup.parseBodyFragment(html).text().isBlank(); }
}
