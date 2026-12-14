package com.nextify.blog.listener;

import com.nextify.blog.event.ArticleKnowledgeSyncEvent;
import com.nextify.blog.service.KnowledgeIndexService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
public class ArticleKnowledgeSyncListener {

    @Resource
    private KnowledgeIndexService knowledgeIndexService;

    @Async("ragTaskExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onArticleChanged(ArticleKnowledgeSyncEvent event){
        if(event == null || event.articleId() == null)
            return;
        try {
            if (event.action() == ArticleKnowledgeSyncEvent.Action.INDEX) {
                knowledgeIndexService.indexArticle(event.articleId());
            } else {
                knowledgeIndexService.removeArticle(event.articleId());
            }
        }catch (Exception e){
            log.error("异步同步文章知识库索引失败: articleId={}, action={}, err={}",
                event.articleId(), event.action(), e.getMessage(), e);
        }
    }

}
