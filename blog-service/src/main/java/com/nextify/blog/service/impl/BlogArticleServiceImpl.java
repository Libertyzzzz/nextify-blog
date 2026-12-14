package com.nextify.blog.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.nextify.blog.dto.ArticlePublishRequest;
import com.nextify.blog.entity.BlogArticle;
import com.nextify.blog.entity.BlogArticleTag;
import com.nextify.blog.entity.BlogCategory;
import com.nextify.blog.entity.BlogComment;
import com.nextify.blog.entity.BlogTag;
import com.nextify.blog.enums.PublishStatusEnum;
import com.nextify.blog.event.ArticleKnowledgeSyncEvent;
import com.nextify.blog.mapper.BlogArticleMapper;
import com.nextify.blog.mapper.BlogArticleTagMapper;
import com.nextify.blog.mapper.BlogCategoryMapper;
import com.nextify.blog.mapper.BlogCommentMapper;
import com.nextify.blog.mapper.BlogTagMapper;
import com.nextify.blog.service.BlogArticleService;
import com.nextify.blog.service.BlogTagService;
import com.nextify.blog.service.ImageService; // 导入 ImageService
import com.nextify.blog.vo.ArticleDetailVO;
import com.nextify.blog.vo.ArticleListItemVO;
import com.nextify.blog.vo.ArticleTagDetailVO;
import com.nextify.blog.vo.BlogTagVo;
import jakarta.annotation.Resource;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class BlogArticleServiceImpl extends ServiceImpl<BlogArticleMapper, BlogArticle> implements BlogArticleService {

    @Autowired
    private BlogArticleTagMapper articleTagMapper;
    @Autowired
    private BlogCategoryMapper categoryMapper;
    @Autowired
    private BlogTagMapper tagMapper;
    @Autowired
    private BlogCommentMapper commentMapper;
    @Resource
    private BlogTagService tagService;
    @Resource
    private ImageService imageService;
    @Resource
    private ApplicationEventPublisher eventPublisher;

    @Override
    public Page<ArticleListItemVO> getHomeArticles(long pageNum, long pageSize, Integer status) {
        Page<BlogArticle> page = new Page<>(pageNum, pageSize);
        Page<BlogArticle> articlePage = this.page(page, new LambdaQueryWrapper<BlogArticle>()
                .eq(BlogArticle::getStatus, null == status ? PublishStatusEnum.PUBLISHED.getCode() : status)
                .eq(BlogArticle::getIsTop, 0)
                .select(BlogArticle.class, info -> !"content".equals(info.getColumn())
                    && !"content_html".equals(info.getColumn()))
                .orderByDesc(BlogArticle::getIsTop)
                .orderByDesc(BlogArticle::getCreateTime));
        return toArticleListItemPage(articlePage, pageNum, pageSize);
    }

    @Override
    public Page<ArticleListItemVO> getAdminArticles(long pageNum, long pageSize, Integer status, Long categoryId, Integer isTop, String keyword) {
        Page<BlogArticle> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<BlogArticle> wrapper = new LambdaQueryWrapper<BlogArticle>()
                .select(BlogArticle.class, info -> !"content".equals(info.getColumn())
                    && !"content_html".equals(info.getColumn()))
                .eq(status != null, BlogArticle::getStatus, status)
                .eq(categoryId != null, BlogArticle::getCategoryId, categoryId)
                .eq(isTop != null, BlogArticle::getIsTop, isTop);
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(BlogArticle::getTitle, kw).or().like(BlogArticle::getSummary, kw));
        }
        wrapper.orderByDesc(BlogArticle::getIsTop)
               .orderByDesc(BlogArticle::getCreateTime);
        Page<BlogArticle> articlePage = this.page(page, wrapper);
        return toArticleListItemPage(articlePage, pageNum, pageSize);
    }

    private Page<ArticleListItemVO> toArticleListItemPage(Page<BlogArticle> articlePage, long pageNum, long pageSize) {
        Map<Long, String> categoryMap = buildCategoryMap(articlePage.getRecords());
        Map<Long, List<String>> articleTags = buildArticleTagNameMap(articlePage.getRecords());
        List<ArticleListItemVO> voList = articlePage.getRecords().stream()
                .map(article -> toArticleListItemVO(article, categoryMap, articleTags))
                .collect(Collectors.toList());

        Page<ArticleListItemVO> result = new Page<>(pageNum, pageSize, articlePage.getTotal());
        result.setRecords(voList);
        return result;
    }

    private ArticleListItemVO toArticleListItemVO(BlogArticle article, Map<Long, String> categoryMap, Map<Long, List<String>> articleTags) {
        ArticleListItemVO vo = new ArticleListItemVO();
        vo.setId(article.getId());
        vo.setTitle(article.getTitle());
        vo.setSubtitle(article.getSubtitle());
        vo.setSummary(article.getSummary());
        vo.setAuthor(article.getAuthor());
        vo.setCoverImg(article.getCoverImg());
        vo.setCardStyle(article.getCardStyle());
        vo.setViewCount(article.getViewCount());
        vo.setIsTop(article.getIsTop());
        vo.setStatus(article.getStatus());
        vo.setCreateTime(article.getCreateTime());
        vo.setCategoryId(article.getCategoryId());
        vo.setCategoryName(categoryMap.get(article.getCategoryId()));
        vo.setTagNames(articleTags.getOrDefault(article.getId(), new ArrayList<>()));
        return vo;
    }

    @Override
    public Page<ArticleListItemVO> searchArticles(String keyword, long pageNum, long pageSize) {
        Page<BlogArticle> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<BlogArticle> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(BlogArticle::getStatus, PublishStatusEnum.PUBLISHED.getCode())
            .select(BlogArticle.class, info -> !"content".equals(info.getColumn())
                && !"content_html".equals(info.getColumn()));
        if (StringUtils.hasText(keyword)) {
            // 使用 MySQL 全文检索语法。注意：{0} 会被安全地替换
            // 这里使用了 boolean mode 以便更好地匹配短语
            queryWrapper.and(wrapper -> wrapper.apply("MATCH(title, content) AGAINST({0} IN BOOLEAN MODE)", keyword));
        }
        queryWrapper.orderByDesc(BlogArticle::getIsTop)
                .orderByDesc(BlogArticle::getCreateTime);

        Page<BlogArticle> articlePage = this.page(page, queryWrapper);

        Map<Long, String> categoryMap = buildCategoryMap(articlePage.getRecords());
        Map<Long, List<String>> articleTags = buildArticleTagNameMap(articlePage.getRecords());
        List<ArticleListItemVO> voList = articlePage.getRecords().stream().map(article -> {
            ArticleListItemVO vo = new ArticleListItemVO();
            vo.setId(article.getId());
            vo.setTitle(article.getTitle());
            vo.setSubtitle(article.getSubtitle());
            vo.setSummary(article.getSummary());
            vo.setAuthor(article.getAuthor());
            vo.setCoverImg(article.getCoverImg());
            vo.setCardStyle(article.getCardStyle());
            vo.setViewCount(article.getViewCount());
            vo.setIsTop(article.getIsTop());
            vo.setCreateTime(article.getCreateTime());
            vo.setCategoryId(article.getCategoryId());
            vo.setCategoryName(categoryMap.get(article.getCategoryId()));
            vo.setTagNames(articleTags.getOrDefault(article.getId(), new ArrayList<>()));
            return vo;
        }).collect(Collectors.toList());

        Page<ArticleListItemVO> result = new Page<>(pageNum, pageSize, articlePage.getTotal());
        result.setRecords(voList);
        return result;
    }

    @Override
    @Transactional
    public ArticleDetailVO getArticleDetail(Long id, Integer status) {
        // 增加阅读量
        baseMapper.incrementViewCount(id);
        BlogArticle article = this.getOne(new LambdaQueryWrapper<BlogArticle>()
                .eq(BlogArticle::getId, id)
                .eq(BlogArticle::getStatus, null == status ? PublishStatusEnum.PUBLISHED.getCode() : status));
        if (article == null) {
            return null;
        }
        Map<Long, String> categoryMap = buildCategoryMap(List.of(article));
        Map<Long, List<String>> articleTags = buildArticleTagNameMap(List.of(article));

        ArticleDetailVO vo = new ArticleDetailVO();
        BeanUtils.copyProperties(article, vo);
        vo.setRenderContent(StringUtils.hasText(article.getContentHtml()) ? article.getContentHtml() : article.getContent());
        vo.setCategoryName(categoryMap.get(article.getCategoryId()));
        vo.setTagNames(articleTags.getOrDefault(article.getId(), new ArrayList<>()));
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long publishArticle(ArticlePublishRequest request) {
        BlogArticle article = new BlogArticle();
        BeanUtils.copyProperties(request, article);
        if (article.getViewCount() == null) {
            article.setViewCount(0);
        }
        if (article.getIsTop() == null) {
            article.setIsTop(0);
        }
        // 保存文章，ID自动回填
        this.save(article);

        // 关联标签
        articleTagMapper.delete(new QueryWrapper<BlogArticleTag>().eq("article_id", article.getId()));
        if (request.getTagIds() != null) {
            for (Long tagId : request.getTagIds()) {
                BlogArticleTag rel = new BlogArticleTag();
                rel.setArticleId(article.getId());
                rel.setTagId(tagId);
                articleTagMapper.insert(rel);
            }
        }

        // 关联图片
        if (request.getImageIds() != null && !request.getImageIds().isEmpty()) {
            imageService.updateImageUsage(request.getImageIds(), article.getId());
        }

        // 索引到 RAG 知识库
        if (PublishStatusEnum.PUBLISHED.getCode().equals(article.getStatus())) {
            eventPublisher.publishEvent(
                new ArticleKnowledgeSyncEvent(article.getId(), ArticleKnowledgeSyncEvent.Action.INDEX)
            );
        }

        return article.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long updateArticle(Long id, ArticlePublishRequest request) {
        BlogArticle existing = this.getById(id);
        if (existing == null) {
            throw new com.nextify.blog.common.exception.BusinessException("文章不存在");
        }
        BlogArticle article = new BlogArticle();
        BeanUtils.copyProperties(request, article);
        article.setId(id);
        if (article.getViewCount() == null) {
            article.setViewCount(existing.getViewCount() == null ? 0 : existing.getViewCount());
        }
        this.updateById(article);

        // 关联标签
        articleTagMapper.delete(new QueryWrapper<BlogArticleTag>().eq("article_id", id));
        if (request.getTagIds() != null) {
            for (Long tagId : request.getTagIds()) {
                BlogArticleTag rel = new BlogArticleTag();
                rel.setArticleId(id);
                rel.setTagId(tagId);
                articleTagMapper.insert(rel);
            }
        }

        // 关联图片
        if (request.getImageIds() != null && !request.getImageIds().isEmpty()) {
            imageService.updateImageUsage(request.getImageIds(), id);
        }

        // 更新 RAG 知识库索引
        boolean wasPublished = PublishStatusEnum.PUBLISHED.getCode().equals(existing.getStatus());
        boolean isPublished = PublishStatusEnum.PUBLISHED.getCode().equals(article.getStatus());
        if (isPublished) {
            eventPublisher.publishEvent(new ArticleKnowledgeSyncEvent(id, ArticleKnowledgeSyncEvent.Action.INDEX));
        } else if (wasPublished) {
            eventPublisher.publishEvent(new ArticleKnowledgeSyncEvent(id, ArticleKnowledgeSyncEvent.Action.REMOVE));
        }
        return id;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteArticle(Long id) {
        BlogArticle article = this.getById(id);
        if (article == null) {
            throw new com.nextify.blog.common.exception.BusinessException("文章不存在");
        }
        article.setStatus(-1);
        this.updateById(article);
        articleTagMapper.delete(new QueryWrapper<BlogArticleTag>().eq("article_id", id));

        // 从知识库中移除分片
        eventPublisher.publishEvent(
            new ArticleKnowledgeSyncEvent(id, ArticleKnowledgeSyncEvent.Action.REMOVE)
        );
    }

    @Override
    public ArticleTagDetailVO getArticleTagDetail(Long id) {
        // 查询该文章下对因的标签ID
        LambdaQueryWrapper<BlogArticleTag> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(BlogArticleTag::getArticleId, id);
        List<BlogArticleTag> blogArticleTags = articleTagMapper.selectList(wrapper);
        List<Long> ids = blogArticleTags.stream().map(BlogArticleTag::getTagId).toList();

        // 根据ID列表查询标签信息
        ArticleTagDetailVO res = new ArticleTagDetailVO();
        res.setArticleId(id);
        res.setTagIds(tagService.getTagInfos(ids));
        return res;
    }

    private Map<Long, String> buildCategoryMap(List<BlogArticle> articles) {
        List<Long> categoryIds = articles.stream()
                .map(BlogArticle::getCategoryId)
                .filter(id -> id != null)
                .distinct()
                .collect(Collectors.toList());
        if (categoryIds.isEmpty()) {
            return new HashMap<>();
        }
        return categoryMapper.selectBatchIds(categoryIds).stream()
                .collect(Collectors.toMap(BlogCategory::getId, BlogCategory::getName, (a, b) -> a));
    }

    private Map<Long, List<String>> buildArticleTagNameMap(List<BlogArticle> articles) {
        List<Long> articleIds = articles.stream().map(BlogArticle::getId).collect(Collectors.toList());
        if (articleIds.isEmpty()) {
            return new HashMap<>();
        }
        List<BlogArticleTag> rels = articleTagMapper.selectList(
                new QueryWrapper<BlogArticleTag>().in("article_id", articleIds));
        if (rels.isEmpty()) {
            return new HashMap<>();
        }
        List<Long> tagIds = rels.stream().map(BlogArticleTag::getTagId).distinct().collect(Collectors.toList());
        Map<Long, String> tagNameMap = tagMapper.selectBatchIds(tagIds).stream()
                .collect(Collectors.toMap(BlogTag::getId, BlogTag::getName, (a, b) -> a));

        Map<Long, List<String>> result = new HashMap<>();
        for (BlogArticleTag rel : rels) {
            String tagName = tagNameMap.get(rel.getTagId());
            if (tagName == null) {
                continue;
            }
            result.computeIfAbsent(rel.getArticleId(), k -> new ArrayList<>()).add(tagName);
        }
        return result;
    }

    @Override
    public List<ArticleListItemVO> getTrending(int limit) {
        LambdaQueryWrapper<BlogArticle> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(BlogArticle::getStatus, PublishStatusEnum.PUBLISHED.getCode())
                .isNotNull(BlogArticle::getCreateTime)
                .select(BlogArticle.class, info -> !"content".equals(info.getColumn())
                    && !"content_html".equals(info.getColumn()));
        List<BlogArticle> allArticles = this.list(wrapper);

//        Map<Long, Long> commentCountMap = allArticles.stream()
//                .collect(Collectors.toMap(
//                        BlogArticle::getId,
//                        article -> commentMapper.selectCount(
//                                new LambdaQueryWrapper<BlogComment>()
//                                        .eq(BlogComment::getArticleId, article.getId())
//                                        .eq(BlogComment::getStatus, 1)
//                        )
//                ));

        Map<Long, Long> commentCountMap = new HashMap<>();
        List<Map<String, Object>> rows = commentMapper.selectMaps(
            new QueryWrapper<BlogComment>()
                .select("article_id", "COUNT(*) AS cnt")
                .eq("status", 1)
                .groupBy("article_id")
        );
        for (Map<String, Object> row : rows) {
            Object aid = row.get("article_id");
            Object cnt = row.get("cnt");
            if (aid != null && cnt != null) {
                commentCountMap.put(((Number) aid).longValue(), ((Number) cnt).longValue());
            }
        }

        LocalDateTime now = LocalDateTime.now();
        List<BlogArticle> sorted = allArticles.stream()
                .sorted((a, b) -> {
                    double scoreA = calcTrendingScore(a, commentCountMap.getOrDefault(a.getId(), 0L), now);
                    double scoreB = calcTrendingScore(b, commentCountMap.getOrDefault(b.getId(), 0L), now);
                    return Double.compare(scoreB, scoreA);
                })
                .limit(limit)
                .collect(Collectors.toList());

        Map<Long, String> categoryMap = buildCategoryMap(sorted);
        Map<Long, List<String>> articleTags = buildArticleTagNameMap(sorted);

        return sorted.stream().map(article -> {
            ArticleListItemVO vo = new ArticleListItemVO();
            vo.setId(article.getId());
            vo.setTitle(article.getTitle());
            vo.setSubtitle(article.getSubtitle());
            vo.setSummary(article.getSummary());
            vo.setAuthor(article.getAuthor());
            vo.setCoverImg(article.getCoverImg());
            vo.setCardStyle(article.getCardStyle());
            vo.setViewCount(article.getViewCount());
            vo.setIsTop(article.getIsTop());
            vo.setStatus(article.getStatus());
            vo.setCreateTime(article.getCreateTime());
            vo.setCategoryId(article.getCategoryId());
            vo.setCategoryName(categoryMap.get(article.getCategoryId()));
            vo.setTagNames(articleTags.getOrDefault(article.getId(), new ArrayList<>()));
            return vo;
        }).collect(Collectors.toList());
    }

    private double calcTrendingScore(BlogArticle article, long commentCount, LocalDateTime now) {
        int views = article.getViewCount() == null ? 0 : article.getViewCount();
        long daysBetween = ChronoUnit.DAYS.between(article.getCreateTime(), now);
        double timeFactor = Math.pow(daysBetween + 2, 1.2);
        return (views * 0.05 + commentCount * 4.0) / timeFactor;
    }

    @Override
    public List<ArticleListItemVO> getFeatured(int limit, int offset) {
        LambdaQueryWrapper<BlogArticle> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(BlogArticle::getStatus, PublishStatusEnum.PUBLISHED.getCode())
               .select(BlogArticle.class, info -> !"content".equals(info.getColumn())
                    && !"content_html".equals(info.getColumn()))
               .orderByDesc(BlogArticle::getIsTop)
               .orderByDesc(BlogArticle::getCreateTime)
               .last("LIMIT " + offset + ", " + limit);
        List<BlogArticle> articles = this.list(wrapper);

        Map<Long, String> categoryMap = buildCategoryMap(articles);
        Map<Long, List<String>> articleTags = buildArticleTagNameMap(articles);

        return articles.stream().map(article -> {
            ArticleListItemVO vo = new ArticleListItemVO();
            vo.setId(article.getId());
            vo.setTitle(article.getTitle());
            vo.setSubtitle(article.getSubtitle());
            vo.setSummary(article.getSummary());
            vo.setAuthor(article.getAuthor());
            vo.setCoverImg(article.getCoverImg());
            vo.setCardStyle(article.getCardStyle());
            vo.setViewCount(article.getViewCount());
            vo.setIsTop(article.getIsTop());
            vo.setStatus(article.getStatus());
            vo.setCreateTime(article.getCreateTime());
            vo.setCategoryId(article.getCategoryId());
            vo.setCategoryName(categoryMap.get(article.getCategoryId()));
            vo.setTagNames(articleTags.getOrDefault(article.getId(), new ArrayList<>()));
            return vo;
        }).collect(Collectors.toList());
    }
}