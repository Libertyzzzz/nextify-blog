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
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.TimeUnit;

@RestController
public class SitemapController {

    private static final MediaType APPLICATION_XML_UTF8 = new MediaType("application", "xml", StandardCharsets.UTF_8);

    @Autowired
    private BlogArticleService articleService;

    @Value("${nextify.site-url:https://nextify.cn}")
    private String siteUrl;

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");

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
        appendStaticUrl(xml, baseUrl + "/blog", "0.9", "daily");
        appendStaticUrl(xml, baseUrl + "/quant-lab", "0.8", "daily");
        appendStaticUrl(xml, baseUrl + "/assessment", "0.8", "weekly");
        appendStaticUrl(xml, baseUrl + "/blog/guestbook", "0.6", "weekly");
        appendStaticUrl(xml, baseUrl + "/downloads", "0.6", "monthly");

        // Published articles (canonical route: /post/{id})
        for (BlogArticle article : articles) {
            xml.append("  <url>\n");
            xml.append("    <loc>").append(baseUrl).append("/post/").append(article.getId()).append("</loc>\n");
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

    private static void appendStaticUrl(StringBuilder xml, String loc, String priority, String changefreq) {
        xml.append("  <url>\n");
        xml.append("    <loc>").append(loc).append("</loc>\n");
        xml.append("    <changefreq>").append(changefreq).append("</changefreq>\n");
        xml.append("    <priority>").append(priority).append("</priority>\n");
        xml.append("  </url>\n");
    }
}