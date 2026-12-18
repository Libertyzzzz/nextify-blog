package com.nextify.blog.controller;

import com.nextify.blog.common.annotaion.PublicApi;
import com.nextify.blog.entity.BlogArticle;
import com.nextify.blog.service.BlogArticleService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Deque;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@RestController
public class SitemapController {

    private static final MediaType APPLICATION_XML_UTF8 = new MediaType("application", "xml", StandardCharsets.UTF_8);
    private static final MediaType APPLICATION_RSS_UTF8 = new MediaType("application", "rss+xml", StandardCharsets.UTF_8);
    private static final ZoneId SHANGHAI_ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter RFC_1123 = DateTimeFormatter.RFC_1123_DATE_TIME;
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("<[^>]+>");
    private static final Pattern MD_SYNTAX_PATTERN = Pattern.compile("[#*>_`~\\[\\]()!]");
    private static final Pattern NON_ASCII_ALNUM = Pattern.compile("[^a-z0-9]+");

    @Autowired
    private BlogArticleService articleService;

    @Value("${nextify.site-url:https://nextifyos.com}")
    private String siteUrl;

    @PublicApi
    @GetMapping(value = "/sitemap.xml", produces = "application/xml;charset=utf-8")
    public ResponseEntity<String> getSitemap() {
        String baseUrl = siteUrl.endsWith("/") ? siteUrl.substring(0, siteUrl.length() - 1) : siteUrl;
        List<BlogArticle> articles = articleService.lambdaQuery()
                .eq(BlogArticle::getStatus, 1)
                .orderByDesc(BlogArticle::getUpdateTime)
                .orderByDesc(BlogArticle::getId)
                .list();

        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");

        appendStaticUrl(xml, baseUrl + "/", "1.0", "daily");
        appendStaticUrl(xml, baseUrl + "/notes", "0.9", "daily");
        appendStaticUrl(xml, baseUrl + "/quant-lab", "0.8", "daily");
        appendStaticUrl(xml, baseUrl + "/tools", "0.9", "weekly");
        appendStaticUrl(xml, baseUrl + "/tools/excel-merge", "0.8", "weekly");
        appendStaticUrl(xml, baseUrl + "/tools/pdf-studio", "0.8", "weekly");
        appendStaticUrl(xml, baseUrl + "/tools/image-compress", "0.8", "weekly");
        appendStaticUrl(xml, baseUrl + "/tools/card-studio", "0.8", "weekly");
        appendStaticUrl(xml, baseUrl + "/tools/fund-calc", "0.8", "weekly");
        appendStaticUrl(xml, baseUrl + "/tools/cron-parser", "0.8", "weekly");
        appendStaticUrl(xml, baseUrl + "/tools/qr-studio", "0.8", "weekly");
        appendStaticUrl(xml, baseUrl + "/tools/jwt-decoder", "0.8", "weekly");
        appendStaticUrl(xml, baseUrl + "/tools/timestamp", "0.8", "weekly");
        appendStaticUrl(xml, baseUrl + "/tools/md5-hash", "0.8", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip", "0.9", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/tokyo-3-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/tokyo-5-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/kyoto-3-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/osaka-3-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/seoul-3-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/seoul-4-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/shanghai-3-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/bangkok-3-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/singapore-3-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/paris-3-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/paris-4-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/london-3-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/london-4-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/rome-3-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/barcelona-3-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/lisbon-3-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/new-york-3-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/trip/guides/new-york-4-day-itinerary", "0.85", "weekly");
        appendStaticUrl(xml, baseUrl + "/notes/guestbook", "0.6", "weekly");
        appendStaticUrl(xml, baseUrl + "/resources", "0.7", "monthly");
        appendStaticUrl(xml, baseUrl + "/shred", "0.7", "monthly");

        // Published articles (canonical route: /notes/{id}[-slug])
        for (BlogArticle article : articles) {
            xml.append("  <url>\n");
            xml.append("    <loc>").append(baseUrl).append(buildArticlePath(article.getId(), article.getTitle())).append("</loc>\n");
            if (article.getUpdateTime() != null) {
                xml.append("    <lastmod>").append(article.getUpdateTime().format(DATE_TIME_FORMATTER)).append("</lastmod>\n");
            } else if (article.getCreateTime() != null) {
                xml.append("    <lastmod>").append(article.getCreateTime().format(DATE_TIME_FORMATTER)).append("</lastmod>\n");
            }
            xml.append("    <changefreq>weekly</changefreq>\n");
            xml.append("    <priority>0.8</priority>\n");
            xml.append("  </url>\n");
        }

        xml.append("</urlset>\n");
        return ResponseEntity.ok()
                .contentType(APPLICATION_XML_UTF8)
                .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePublic())
                .body(xml.toString());
    }

    @PublicApi
    @GetMapping(value = {"/rss", "/rss.xml"}, produces = "application/rss+xml;charset=utf-8")
    public ResponseEntity<String> getRssFeed() {
        String baseUrl = siteUrl.endsWith("/") ? siteUrl.substring(0, siteUrl.length() - 1) : siteUrl;
        List<BlogArticle> articles = articleService.lambdaQuery()
                .eq(BlogArticle::getStatus, 1)
                .orderByDesc(BlogArticle::getCreateTime)
                .orderByDesc(BlogArticle::getId)
                .last("LIMIT 30")
                .list();

        ZonedDateTime lastBuild = ZonedDateTime.now(SHANGHAI_ZONE);
        if (!articles.isEmpty()) {
            LocalDateTime latestDt = articles.get(0).getUpdateTime() != null
                    ? articles.get(0).getUpdateTime()
                    : articles.get(0).getCreateTime();
            if (latestDt != null) {
                lastBuild = latestDt.atZone(SHANGHAI_ZONE);
            }
        }

        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<rss version=\"2.0\" xmlns:atom=\"http://www.w3.org/2005/Atom\">\n");
        xml.append("  <channel>\n");
        xml.append("    <title>").append(escapeXml("NEXTIFY — Cassian 的技术博客")).append("</title>\n");
        xml.append("    <link>").append(escapeXml(baseUrl + "/notes")).append("</link>\n");
        xml.append("    <atom:link href=\"").append(escapeXml(baseUrl + "/rss"))
                .append("\" rel=\"self\" type=\"application/rss+xml\" />\n");
        xml.append("    <description>").append(escapeXml("Cassian 的个人技术博客，记录后端架构、前端工程、AI Agent 与量化实验。")).append("</description>\n");
        xml.append("    <language>zh-CN</language>\n");
        xml.append("    <lastBuildDate>").append(RFC_1123.format(lastBuild)).append("</lastBuildDate>\n");

        for (BlogArticle article : articles) {
            String postUrl = baseUrl + buildArticlePath(article.getId(), article.getTitle());
            LocalDateTime pubDt = article.getCreateTime() != null ? article.getCreateTime() : article.getUpdateTime();
            String desc = article.getSummary();
            if (desc == null || desc.trim().isEmpty()) {
                desc = article.getSubtitle();
            }
            if ((desc == null || desc.trim().isEmpty()) && article.getContent() != null) {
                desc = stripMarkdownAndHtml(article.getContent());
            }
            if (desc == null) {
                desc = "";
            }
            if (desc.length() > 240) {
                desc = desc.substring(0, 240).trim() + "…";
            }

            xml.append("    <item>\n");
            xml.append("      <title>").append(escapeXml(article.getTitle())).append("</title>\n");
            xml.append("      <link>").append(escapeXml(postUrl)).append("</link>\n");
            xml.append("      <guid isPermaLink=\"true\">").append(escapeXml(postUrl)).append("</guid>\n");
            if (pubDt != null) {
                xml.append("      <pubDate>").append(RFC_1123.format(pubDt.atZone(SHANGHAI_ZONE))).append("</pubDate>\n");
            }
            xml.append("      <description>").append(escapeXml(desc)).append("</description>\n");
            xml.append("    </item>\n");
        }

        xml.append("  </channel>\n");
        xml.append("</rss>\n");

        return ResponseEntity.ok()
                .contentType(APPLICATION_RSS_UTF8)
                .cacheControl(CacheControl.maxAge(30, TimeUnit.MINUTES).cachePublic())
                .header("X-Robots-Tag", "noindex, follow")
                .body(xml.toString());
    }

    private static String buildArticlePath(Long id, String title) {
        String slug = slugifyAsciiTitle(title);
        return slug.isEmpty() ? "/notes/" + id : "/notes/" + id + "-" + slug;
    }

    private static String slugifyAsciiTitle(String title) {
        if (title == null) {
            return "";
        }
        String s = NON_ASCII_ALNUM.matcher(title.trim().toLowerCase(Locale.ROOT)).replaceAll("-");
        s = s.replaceAll("^-+|-+$", "");
        if (s.length() > 50) {
            s = s.substring(0, 50);
            int lastDash = s.lastIndexOf('-');
            if (lastDash > 0) {
                s = s.substring(0, lastDash);
            }
            s = s.replaceAll("-+$", "");
        }
        return s.length() >= 2 ? s : "";
    }

    private static String escapeXml(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        return raw.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    private static String stripMarkdownAndHtml(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String clean = HTML_TAG_PATTERN.matcher(raw).replaceAll(" ");
        clean = MD_SYNTAX_PATTERN.matcher(clean).replaceAll(" ");
        return clean.replaceAll("\\s+", " ").trim();
    }

    private static void appendStaticUrl(StringBuilder xml, String loc, String priority, String changefreq) {
        xml.append("  <url>\n");
        xml.append("    <loc>").append(loc).append("</loc>\n");
        xml.append("    <changefreq>").append(changefreq).append("</changefreq>\n");
        xml.append("    <priority>").append(priority).append("</priority>\n");
        xml.append("  </url>\n");
    }
}