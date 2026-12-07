package com.profans.elmospace

internal object WebDarkThemeStyles {
    const val PALETTE = """
        :root {
            --elmo-web-surface: #1a1d20;
            --elmo-web-placeholder: #292d31;
            --elmo-web-text: #f3f1ed;
            --elmo-web-muted: #b5b9be;
            --elmo-web-divider: rgba(255,255,255,.13);
        }
    """

    const val GUIDE_COLLECTION = """
        .collection-page :is(.collection-main, .post-list, .post-item) {
            background-color: var(--elmo-web-surface) !important;
        }
        .collection-page .post-item {
            border-color: var(--elmo-web-divider) !important;
        }
        .collection-page .post-item .cover-img {
            background-color: var(--elmo-web-placeholder) !important;
        }
        .collection-page .post-info .post-title {
            color: var(--elmo-web-text) !important;
        }
        .collection-page :is(.post-meta, .post-meta .author, .post-meta .date, .empty-state, .empty-state p) {
            color: var(--elmo-web-muted) !important;
        }
    """
}
