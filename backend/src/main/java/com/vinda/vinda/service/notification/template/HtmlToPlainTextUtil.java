package com.vinda.vinda.service.notification.template;

/**
 * R-EMAIL-01: Converts HTML email body to a plain-text alternative.
 *
 * Purpose: eliminates the MIME_HTML_ONLY SpamAssassin flag (+0.1..+1.5 score penalty)
 * that fires when an email contains only a text/html part. RFC 2046 recommends
 * multipart/alternative with both text/plain and text/html in every transactional email.
 *
 * No external dependency (Jsoup not in pom.xml). Regex-based; sufficient for the
 * table-based layout produced by BaseEmailLayout — not a general-purpose HTML parser.
 *
 * Converts:
 *  - <br>, <br/>, <br /> → newline
 *  - </p>, </tr>, </div>, </h1..h6> → newline
 *  - &nbsp; → space
 *  - &amp; → &, &lt; → <, &gt; → >
 *  - All remaining tags stripped
 *  - Consecutive blank lines collapsed to one
 */
public final class HtmlToPlainTextUtil {

    private HtmlToPlainTextUtil() { /* utility class */ }

    /**
     * Strips HTML markup from the given string and returns readable plain text.
     *
     * @param html  Full HTML string (e.g. output of BaseEmailLayout.wrap)
     * @return      Plain-text version suitable for the text/plain MIME part
     */
    public static String convert(String html) {
        if (html == null || html.isBlank()) return "";

        String text = html;

        // Hidden preheader div — remove the whole thing (contains duplicate preview text)
        text = text.replaceAll("(?is)<div[^>]*display:none[^>]*>.*?</div>", "");

        // Block-level tags → newline before stripping
        // Covers: <br>, </p>, </tr>, </li>, </div>, </h1..h6>, </td>
        text = text.replaceAll("(?i)<br\\s*/?>", "\n");
        text = text.replaceAll("(?i)</(?:p|tr|li|div|h[1-6]|td|th|section|article)>", "\n");

        // Strip all remaining tags
        text = text.replaceAll("<[^>]+>", "");

        // HTML entities
        text = text.replace("&nbsp;", " ");
        text = text.replace("&amp;", "&");
        text = text.replace("&lt;", "<");
        text = text.replace("&gt;", ">");
        text = text.replace("&quot;", "\"");
        text = text.replace("&#39;", "'");

        // Collapse 3+ consecutive newlines to 2
        text = text.replaceAll("\n{3,}", "\n\n");

        // Trim leading/trailing whitespace per line
        String[] lines = text.split("\n");
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            sb.append(line.stripTrailing()).append("\n");
        }

        return sb.toString().strip();
    }
}
