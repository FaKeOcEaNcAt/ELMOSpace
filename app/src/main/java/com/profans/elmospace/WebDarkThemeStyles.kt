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

    const val MY_GAME_CARD = """
        .home_main .content > .my_card {
            background-color: #322817 !important;
            background-blend-mode: multiply !important;
            box-shadow: inset 0 0 0 1px #6a5030, inset 0 -16px 28px #17130d80 !important;
            color: #f2e6d2 !important;
        }
        .home_main .content > .my_card .my_card_t > div > p:first-child {
            color: #f2e6d2 !important;
        }
        .home_main .content > .my_card :is(.my_card_t > div > p:last-child, .my_card_b > div > p:first-child) {
            color: #d4b276 !important;
        }
        .home_main .content > .my_card .my_card_b > div > p:last-child {
            color: #b9ac98 !important;
        }
    """

    const val PROFILE_COMMENTS = """
        #content_f.content_f .com_item > div:last-child {
            background: var(--elmo-web-placeholder) !important;
            border-color: var(--elmo-web-divider) !important;
            color: var(--elmo-web-text) !important;
        }
        #content_f.content_f .com_item > p img:not(
            .emoji, .emoji *, [class*="emoticon"], [class*="emoticon"] *
        ) {
            filter: var(--elmo-post-image-filter, brightness(.68)) !important;
            transition: filter 120ms linear;
        }
    """

    const val FAN_FOLLOW_LABEL = """
        .van-list .head_item > .van-button :is(.van-button__content, .van-button__text) {
            background: transparent !important;
        }
    """

    fun postImageFilter(strength: Int): String {
        val level = strength.coerceIn(0, 100)
        return if (level == 0) "none" else "brightness(${(1000 - 9 * level) / 1000.0})"
    }

    const val POINTS_LEVEL_TABLE_DIMMING = """
        .content > .content_rule > img:last-child {
            filter: var(--elmo-post-image-filter, brightness(.676)) !important;
        }
    """

    const val POST_IMAGE_DIMMING = """
        :is(.card_item, .card_item_1) :is(.img_box, [class*="image-grid"], [class*="img-grid"]) img,
        :is(
            :is(#scroll-area, .scroll-area) > .card_item .card_m1 > div:not(.card_tit) img,
            :is(.card_con_text, .card_con_reply_con, .card_con_reply_r > div) img.showImg
        ):not(
            .emoji, .emoji *, [class*="emoticon"], [class*="emoticon"] *, .vel-modal *, .vel-img
        ) {
            filter: var(--elmo-post-image-filter, brightness(.68)) !important;
            transition: filter 120ms linear;
        }
        .vel-modal img.vel-img {
            filter: var(--elmo-post-image-filter, brightness(.68)) !important;
        }
        .vel-modal img.vel-img[data-elmo-eye-mask-off] {
            filter: none !important;
        }
        .vel-modal[data-elmo-eye-mask] img.vel-img {
            max-height: min(80vh, max(50vh, calc(100vh - 108px))) !important;
        }
        @media (max-width: 750px) {
            .vel-modal[data-elmo-eye-mask] img.vel-img {
                max-height: min(95vh, max(50vh, calc(100vh - 108px))) !important;
            }
        }
        .vel-modal > .elmo-eye-mask-toggle {
            position: absolute;
            z-index: 2;
            box-sizing: border-box;
            max-width: calc(100% - 24px);
            min-height: 38px;
            padding: 6px 14px;
            border: 1px solid rgba(255,255,255,.27);
            border-radius: 999px;
            background: #25292d !important;
            color: var(--elmo-web-text) !important;
            font: inherit;
            font-size: 14px;
            line-height: 1.3;
            white-space: nowrap;
            touch-action: manipulation;
        }
        .vel-modal > .elmo-eye-mask-toggle:focus-visible {
            outline: 2px solid var(--elmo-web-accent);
            outline-offset: 2px;
        }
    """

    const val POST_VOTE = """
        #scroll-area .tp {
            background-color: var(--elmo-web-surface) !important;
            border-color: var(--elmo-web-divider) !important;
            color: var(--elmo-web-text) !important;
        }
        #scroll-area .tp :is(.tp_t, .tp_item, .tp_dec, .tp_item_m1) {
            color: var(--elmo-web-text) !important;
            border-color: var(--elmo-web-divider) !important;
        }
        #scroll-area .tp :is(.tp_date, .tp_t span) { color: var(--elmo-web-muted) !important; }
        #scroll-area .tp :is(.van-checkbox, .van-radio) { background-color: transparent !important; }
        #scroll-area .tp :is(.van-checkbox__icon, .van-radio__icon) .van-icon {
            border-color: var(--elmo-web-muted) !important;
        }
        #scroll-area .tp :is(.van-checkbox__icon--checked, .van-radio__icon--checked) .van-icon {
            background-color: var(--elmo-web-accent) !important;
            border-color: var(--elmo-web-accent) !important;
            color: white !important;
        }
        #scroll-area .tp .van-button__content { background: transparent !important; }
    """

    const val ENDLESS_RANK_BADGE = """
        .endless-rank-badge > b {
            color: var(--elmo-web-muted) !important;
        }
    """

    const val THREAD_CONTENT_SURFACE = """
        :is(#scroll-area, .scroll-area) :is(.card_m1, .card_con, .comment_reply_box, .card_con_reply) {
            background-color: var(--elmo-web-surface) !important;
        }
        :is(#scroll-area, .scroll-area) > .card_item .card_m1 > :is(div, p):not(.tp, .hide),
        :is(.card_con_text, .card_con_reply_con, .card_con_reply_r > div),
        :is(
            :is(#scroll-area, .scroll-area) > .card_item .card_m1,
            .card_con_text, .card_con_reply_con, .card_con_reply_r > div
        ) :is(div, p, span, font, b, strong, i, em, s, u, mark, a, img.emoji, img[class*="emoticon"]):not(
            .tp, .tp *, .hide, .hide *
        ) {
            background: transparent !important;
        }
    """

    const val EDITOR_TOOLS = """
        .div-editor-actions > :is(img, .image_icon),
        .declare-settings .settings-trigger > img {
            filter: brightness(0) invert(.9) !important;
        }
        .div-editor-actions .image_icon > input.file-btn[type="file"] {
            opacity: 0 !important;
            background: transparent !important;
        }
        .div-editor-actions > .fullscreen-button {
            position: relative;
            appearance: none;
            background: transparent !important;
            box-shadow: none !important;
            -webkit-tap-highlight-color: transparent;
        }
        .div-editor-actions > .fullscreen-button:focus:not(:focus-visible) { outline: none; }
        .div-editor-actions > .fullscreen-button:focus-visible { outline: 2px solid var(--elmo-web-accent); }
        .div-editor-actions > .fullscreen-button > img { opacity: 0 !important; }
        .div-editor-actions > .fullscreen-button::before {
            content: '';
            position: absolute;
            inset: 14%;
            pointer-events: none;
            background-color: var(--elmo-web-text);
            mask: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'%3E%3Cpath fill='none' stroke='black' stroke-width='1.8' stroke-linecap='round' stroke-linejoin='round' d='M4 9V4h5m6 0h5v5m0 6v5h-5m-6 0H4v-5'/%3E%3C/svg%3E") center / contain no-repeat;
        }
        .div-editor-actions > .fullscreen-button[aria-pressed="true"]::before {
            mask-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'%3E%3Cpath fill='none' stroke='black' stroke-width='1.8' stroke-linecap='round' stroke-linejoin='round' d='M4 9h5V4m6 0v5h5m0 6h-5v5m-6 0v-5H4'/%3E%3C/svg%3E");
        }
        .declare-settings > .settings-trigger[aria-expanded="true"] {
            background-color: var(--elmo-web-placeholder) !important;
        }
        .declare-settings .declare-popover {
            background-color: var(--elmo-web-surface) !important;
            color: var(--elmo-web-text) !important;
            border-color: var(--elmo-web-divider) !important;
            box-shadow: 0 4px 18px #0008 !important;
        }
        .declare-popover :is(.declare-option, .declare-label, .ai-content-option) {
            color: var(--elmo-web-text) !important;
        }
        .declare-popover .declare-mark { border-color: var(--elmo-web-muted) !important; }
        .declare-popover :is([aria-pressed="true"], :has(> input:checked)) > .declare-mark {
            background-color: var(--elmo-web-accent) !important;
            border-color: var(--elmo-web-accent) !important;
        }
        .van-popup:has(> .emoji_box) :is(.emoji_types, .van-action-sheet__cancel) {
            background-color: var(--elmo-web-placeholder) !important;
            color: var(--elmo-web-text) !important;
        }
        .van-popup:has(> .emoji_box) .emoji_types .ac {
            background-color: var(--elmo-web-accent) !important;
        }
        .embed-form-popup .vote_form, .van-popup .video_box {
            background-color: var(--elmo-web-surface) !important;
            color: var(--elmo-web-text) !important;
        }
        .embed-form-popup .vote_form :is(.v_t, .v_item),
        .embed-form-popup .vote_form .van-cell::after {
            border-color: var(--elmo-web-divider) !important;
        }
        .embed-form-popup .vote_form :is(.v_t, .v_item1, .num_box, .van-icon-close),
        .div-rich-editor .mx-icon-calendar, .vote-options-popup .mx-icon-calendar {
            color: var(--elmo-web-text) !important;
        }
        .embed-form-popup .vote_form .v_add { color: var(--elmo-web-accent) !important; }
        .embed-form-popup .vote_form .mx-input {
            border-color: var(--elmo-web-divider) !important;
            box-shadow: none !important;
        }
        .mx-datepicker-main.mx-datepicker-popup {
            background-color: var(--elmo-web-surface) !important;
            color: var(--elmo-web-muted) !important;
            border-color: var(--elmo-web-divider) !important;
        }
        .mx-datepicker-popup :is(.mx-btn, .mx-table td, .mx-table th) { color: inherit !important; }
        .mx-datepicker-popup .mx-table-date :is(thead, thead tr, thead th) {
            background: var(--elmo-web-surface) !important;
            color: var(--elmo-web-text) !important;
        }
        .mx-datepicker-popup :is(.mx-datepicker-footer, .mx-time, .mx-time-header, .mx-time-column) {
            background-color: var(--elmo-web-surface) !important;
            border-color: var(--elmo-web-divider) !important;
        }
        .mx-datepicker-popup :is(.cell, .mx-time-item):not(.disabled):hover {
            background-color: var(--elmo-web-placeholder) !important;
        }
        .mx-datepicker-popup :is(.cell, .mx-time-item).disabled {
            background-color: transparent !important;
            color: #777d82 !important;
        }
        .mx-datepicker-popup :is(.cell, .mx-time-item).active {
            background-color: var(--elmo-web-accent) !important;
            color: white !important;
        }
        :is(.post_box.has-mobile-tools, .embed-form-popup, .van-popup .video_box) .van-button__content {
            background: transparent !important;
        }
    """
}
