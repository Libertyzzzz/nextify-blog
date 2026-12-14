package com.nextify.blog.event;

public record ArticleKnowledgeSyncEvent(Long articleId, Action action) {
    public enum Action {
        INDEX,
        REMOVE
    }
}
