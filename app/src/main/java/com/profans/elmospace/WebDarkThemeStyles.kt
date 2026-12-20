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
        .home_main .content > .my_card,
        .home_main .content > .my_card :is(div, p, span) {
            color: #fff !important;
            -webkit-text-fill-color: currentColor !important;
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

    const val DAILY_SIGN = """
        .sign-in-panel, .sign-in-panel .sign-panel-stage, .sign-in-panel .sign-panel-sheet {
            background-color: #101214 !important;
            color: var(--elmo-web-text) !important;
        }
        /* 页头操作图标画在第一层背景图上，不能直接删图。 */
        .sign-in-panel .sign-panel-sheet {
            isolation: isolate;
            background-blend-mode: normal, multiply !important;
        }
        .sign-in-panel .sign-panel-sheet::before {
            content: "";
            position: absolute;
            inset: 0;
            z-index: -1;
            pointer-events: none;
            background: linear-gradient(#10121455, #10121455 230px, #101214 305px);
        }
        .sign-in-panel.is-mobile .sign-panel-sheet::before {
            background: linear-gradient(#10121455, #10121455 calc(min(48vw, 264px) - .44rem), #101214 min(48vw, 264px));
        }
        .sign-in-panel .sign-panel-body, .sign-in-panel .sign-limited,
        .sign-in-panel .sign-panel-placeholder .sign-panel-load-status,
        .sign-dialog, .sign-share-popup .sign-share-copy {
            background: var(--elmo-web-surface) !important;
            color: var(--elmo-web-text) !important;
        }
        .sign-dialog::before { background-image: none !important; border-image: none !important; }
        .van-popup:is(.sign-dialog-popup, .sign-panel-popup) { background: transparent !important; }
        .sign-in-panel .sign-month-heading, .sign-dialog :is(th, td, .sign-recommendations a) {
            border-color: var(--elmo-web-divider) !important;
        }
        .sign-in-panel :is(.sign-limited-rewards, .sign-month-rewards) > button.sign-reward,
        .sign-dialog .sign-recommendations a:not(.sign-more-link),
        .sign-dialog .sign-score button, .sign-in-panel .sign-panel-placeholder :is(.sign-placeholder-bar, .sign-placeholder-block) {
            background-color: var(--elmo-web-placeholder) !important;
            color: var(--elmo-web-text) !important;
        }
        .sign-in-panel :is(.sign-limited-rewards, .sign-month-rewards) > button.sign-reward::before {
            background: #41474e !important;
        }
        .sign-in-panel .sign-reward.is-current {
            box-shadow: inset 0 0 0 2px var(--elmo-web-accent) !important;
        }
        .sign-in-panel .sign-month-heading button.is-unavailable {
            background: #41474e !important;
            color: var(--elmo-web-text) !important;
        }
        .sign-dialog :is(h2, h3, .sign-rules, .sign-success-title, .sign-tomorrow-count, .sign-record-pages, .sign-record-pages button, th) {
            color: var(--elmo-web-text) !important;
            background-color: transparent !important;
        }
        .sign-in-panel .sign-activity-time, .sign-dialog :is(.sign-dialog-caption, td, .sign-recommendation-meta, .sign-history-range-note, .sign-makeup-date) {
            color: var(--elmo-web-muted) !important;
        }
        .sign-in-panel .sign-month-heading strong, .sign-dialog :is(strong, .sign-score button, .sign-more-link, .sign-record-pages .active) {
            color: var(--elmo-web-accent) !important;
        }
        .sign-dialog .sign-feedback { color: #ffab90 !important; }
        .sign-dialog .sign-dialog-close { filter: brightness(0) invert(.85) !important; }
    """

    const val POINTS_CENTER = """
        .content.points-screen, .points-screen .points-panel {
            background: #101214 !important;
            color: var(--elmo-web-text) !important;
        }
        .points-screen .points-card {
            background: var(--elmo-web-surface) !important;
            box-shadow: inset 0 0 0 1px var(--elmo-web-divider) !important;
        }
        .points-screen .points-header h1, .points-panel .points-card :is(
            .identity-name, h2, .task-row, .task-name, .task-count
        ) {
            color: var(--elmo-web-text) !important;
            -webkit-text-fill-color: currentColor !important;
            border-color: var(--elmo-web-divider) !important;
        }
        .points-panel .points-card :is(.task-row, .task-copy, .task-status, .task-reward, .experience, .score) {
            background: transparent !important;
        }
        .points-panel .points-card :is(.experience, .experience span, .task-reward, .task-status) {
            color: var(--elmo-web-muted) !important;
        }
        .points-panel .profile .van-progress { background-color: #393e43 !important; }
        .points-panel .profile .van-progress__portion { background-color: var(--elmo-web-accent) !important; }
        .points-panel :is(.profile-name a, .balance .score, .task-status button) {
            color: var(--elmo-web-accent) !important;
        }
        .points-panel .balance .exchange-link {
            background: var(--elmo-web-placeholder) !important;
            box-shadow: inset 0 0 0 1px var(--elmo-web-accent);
            color: var(--elmo-web-text) !important;
        }
    """

    const val POINTS_RECORDS = """
        .content.points-records, .points-records .record-panel .van-list {
            background: #101214 !important;
        }
        .points-records :is(.record-card, .record-tabs) {
            background: var(--elmo-web-surface) !important;
        }
        .points-records .record-tabs button {
            color: var(--elmo-web-muted) !important;
            background: transparent !important;
        }
        .points-records .record-tabs button[aria-pressed=true] {
            background: var(--elmo-web-placeholder) !important;
            color: var(--elmo-web-text) !important;
            box-shadow: inset 0 -2px var(--elmo-web-accent);
        }
        .points-records .record-card .record-row {
            background: transparent !important;
            border-color: var(--elmo-web-divider) !important;
        }
        .points-records .record-card :is(.record-detail p, .record-score) {
            color: var(--elmo-web-text) !important;
        }
        .points-records .record-card .record-detail span,
        .points-records .record-panel .van-list :is(.van-list__finished-text, .van-list__error-text, .van-loading__text) {
            color: var(--elmo-web-muted) !important;
        }
    """

    const val POINTS_RULES = """
        .content > .content_rule {
            background: var(--elmo-web-surface) !important;
            color: var(--elmo-web-text) !important;
        }
        .content .content_rule :is(p, b, th, td) {
            background: transparent !important;
            color: var(--elmo-web-text) !important;
        }
        .content .content_rule .level-table,
        .content .content_rule .level-table :is(td, th) {
            border-color: var(--elmo-web-divider) !important;
        }
        .content .content_rule .level-table th { background: #353a40 !important; }
        .content .content_rule .level-table tbody tr:nth-child(odd) {
            background: var(--elmo-web-surface) !important;
        }
        .content .content_rule .level-table tbody tr:nth-child(even) {
            background: var(--elmo-web-placeholder) !important;
        }
        /* 旧版仍使用整张经验对照图。 */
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

    const val PROFILE_AND_PLAYING = """
        .content .top .mine_box {
            box-shadow: 0 2px 12px rgba(0, 0, 0, 0.35) !important;
        }
        .content .top .mine_box .avatar_box {
            background-color: transparent !important;
        }
        .content .profile-shortcuts > :is(a, button),
        .van-popup.playing-dialog {
            background: var(--elmo-web-surface) !important;
            color: var(--elmo-web-text) !important;
            box-shadow: inset 0 0 0 1px var(--elmo-web-divider) !important;
        }
        .content .profile-shortcuts strong {
            color: var(--elmo-web-text) !important;
        }
        .content .profile-shortcuts small {
            color: var(--elmo-web-muted) !important;
        }
        .community-identity .playing-chip, .playing-dialog .playing-options button {
            background: var(--elmo-web-placeholder) !important;
            color: var(--elmo-web-text) !important;
        }
        .community-identity :is(.playing-chip, .identity-tower, .playing-value),
        .playing-dialog .playing-options button :is(strong, .playing-value) {
            color: var(--elmo-web-text) !important;
            -webkit-text-fill-color: currentColor !important;
        }
        .playing-dialog .playing-options button::before {
            border-color: var(--elmo-web-divider) !important;
        }
        .playing-dialog .playing-options button[aria-pressed=true] {
            border-color: var(--elmo-web-accent) !important;
        }
        .playing-dialog .playing-options button[aria-pressed=true]::after {
            background: var(--elmo-web-accent) !important;
        }
        .van-popup.playing-dialog::before {
            content: attr(aria-label);
            position: absolute;
            inset: 0 15% auto;
            height: 24%;
            display: grid;
            place-items: center;
            font-size: .16rem;
            font-weight: bold;
            pointer-events: none;
        }
        .playing-dialog .playing-close { filter: brightness(0) invert(1) !important; }
        .playing-dialog .playing-error { color: #ff9890 !important; }
        .playing-dialog .playing-confirm {
            background: var(--elmo-web-accent) !important;
            color: white !important;
        }
    """

    const val THREAD_CONTENT_SURFACE = """
        .content .card_item:not(.all-replies-popup .card_item) {
            box-shadow: 0 2px 12px rgba(0, 0, 0, 0.35) !important;
        }

        /* Vant can mount the help popover outside the post card. */
        body p.ai-content-tip,
        .van-popover:has(.ai-content-tip) .van-popover__content {
            background: var(--elmo-web-placeholder) !important;
            color: var(--elmo-web-text) !important;
            -webkit-text-fill-color: currentColor !important;
            border-color: var(--elmo-web-divider) !important;
        }
        .van-popover:has(.ai-content-tip) .van-popover__arrow {
            color: var(--elmo-web-placeholder) !important;
        }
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

    // 发布、编辑、评论和消息快速回复共用同一个表情面板，不按路由拆分。
    const val STICKER_PANEL = """
        .mobile-sticker-panel {
            background: var(--elmo-web-surface) !important;
            color: var(--elmo-web-text) !important;
        }
        .mobile-sticker-panel :is(.sticker-bar, .sticker-backspace) {
            background: var(--elmo-web-placeholder) !important;
        }
        .mobile-sticker-panel :is(.sticker-list p, .sticker-status) {
            color: var(--elmo-web-muted) !important;
        }
        .mobile-sticker-panel .sticker-grid button span {
            background: transparent !important;
            color: var(--elmo-web-text) !important;
        }
        .mobile-sticker-panel .sticker-bar button[aria-pressed=true] img {
            outline: 2px solid var(--elmo-web-accent);
            outline-offset: -2px;
            border-color: transparent !important;
        }
        .mobile-sticker-panel .sticker-backspace img,
        .mobile-sticker-panel .sticker-bar > button img,
        .comment-compose-popup .comment-sticker-trigger {
            filter: brightness(0) invert(.9) !important;
        }
        .van-popup > .emoji_types,
        .van-popup:has(> .emoji_box) :is(.emoji_types, .van-action-sheet__cancel) {
            background-color: var(--elmo-web-placeholder) !important;
            color: var(--elmo-web-text) !important;
        }
        .van-popup > .emoji_types > div > .ac,
        .van-popup:has(> .emoji_box) .emoji_types .ac {
            background-color: var(--elmo-web-accent) !important;
        }
        .van-popup:has(> .emoji_types) > .van-action-sheet__cancel {
            color: var(--elmo-web-text) !important;
        }
        .van-popup:has(> .emoji_types) > .van-action-sheet__cancel::before {
            background-color: var(--elmo-web-divider) !important;
        }
    """

    const val EDITOR_TOOLS = """
        .mobile-editor-menus .menu-anchor > .panel,
        .mobile-editor-menus .menu-anchor > .panel::after {
            background: var(--elmo-web-surface) !important;
            color: var(--elmo-web-text) !important;
        }
        .mobile-editor-menus .panel.more button img,
        .mobile-editor-menus .trigger .compose-icon,
        .div-editor-actions [data-sticker-trigger] .compose-icon {
            filter: brightness(0) invert(.9) !important;
        }
        .mobile-editor-menus .menu-anchor > .panel {
            box-shadow: 0 3px 14px #0009, inset 0 0 0 1px var(--elmo-web-divider) !important;
        }
        .mobile-editor-menus .panel.format .swatches {
            border-color: var(--elmo-web-divider) !important;
        }
        .mobile-editor-menus .swatches button span {
            box-shadow: inset 0 0 0 1px rgba(255,255,255,.3);
        }
        .mobile-editor-menus .swatches button[aria-pressed=true] span {
            outline-color: var(--elmo-web-accent) !important;
        }
        .mobile-editor-menus .formats button { color: var(--elmo-web-text) !important; }
        .mobile-editor-menus .formats button span { color: inherit !important; }
        .mobile-editor-menus .formats button[aria-pressed=true] {
            color: var(--elmo-web-accent) !important;
        }
        .mobile-editor-menus .formats .align-icon i { background: currentColor !important; }
        .mobile-editor-menus .trigger[aria-expanded=true],
        .div-editor-actions [data-sticker-trigger][aria-expanded=true] {
            background: var(--elmo-web-placeholder) !important;
            border-radius: .05rem;
        }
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
