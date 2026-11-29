package com.nextify.blog.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.nextify.blog.dto.ArticlePublishRequest;
import com.nextify.blog.entity.BlogArticle;
import com.nextify.blog.vo.ArticleDetailVO;
import com.nextify.blog.vo.ArticleListItemVO;
import com.nextify.blog.vo.ArticleTagDetailVO;

import java.util.List;

public interface BlogArticleService extends IService<BlogArticle> {

    Page<ArticleListItemVO> getHomeArticles(long pageNum, long pageSize, Integer status);

    Page<ArticleListItemVO> getAdminArticles(long pageNum, long pageSize, Integer status, Long categoryId, Integer isTop, String keyword);

    /**
     * 搜索文章
     * @param keyword 关键词
     * @param pageNum 页码
     * @param pageSize 每页数量
     * @return 文章列表分页
     */
    Page<ArticleListItemVO> searchArticles(String keyword, long pageNum, long pageSize);

    ArticleDetailVO getArticleDetail(Long id, Integer status);

    Long publishArticle(ArticlePublishRequest request);

    Long updateArticle(Long id, ArticlePublishRequest request);

    void deleteArticle(Long id);

    ArticleTagDetailVO getArticleTagDetail(Long id);

    List<ArticleListItemVO> getTrending(int limit);

    List<ArticleListItemVO> getFeatured(int limit, int offset);
}