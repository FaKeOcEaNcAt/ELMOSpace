package com.profans.elmospace

import com.profans.elmospace.WebConstants.SIGN_IN_URL
import com.profans.elmospace.WebConstants.SIGN_STATUS_URL

object AutoSignInScript {
    const val RESULT_SUCCESS = "success"
    const val RESULT_ALREADY_DONE = "already_done"
    const val RESULT_NOT_LOGGED_IN = "not_logged_in"
    const val RESULT_FAILED = "failed"

    fun build(bridgeName: String, callbackName: String): String =
        """
        (function() {
            const bridge = window.$bridgeName;
            const token = localStorage.getItem('key');
            if (!bridge || !token) {
                if (bridge) bridge.$callbackName('$RESULT_NOT_LOGGED_IN');
                return;
            }

            const headers = {
                'Content-Type': 'application/json',
                'Accept': 'application/json',
                'Authorization': token
            };
            const finish = function(result) {
                bridge.$callbackName(result);
            };
            const request = async function(url) {
                const controller = new AbortController();
                const timeoutId = setTimeout(function() { controller.abort(); }, 15000);
                try {
                    const response = await fetch(url, {
                        method: 'POST', headers: headers, body: '{}', signal: controller.signal
                    });
                    if (response.status === 401 || response.status === 403) {
                        throw new Error('login_invalid');
                    }
                    const body = await response.json();
                    const code = String(body.Code);
                    if (['10004', '30018', '401', '403'].includes(code)) {
                        throw new Error('login_invalid');
                    }
                    if (!response.ok || code !== '0') throw new Error('request_failed');
                    return body.data;
                } finally {
                    clearTimeout(timeoutId);
                }
            };
            const track = function(data) {
                const count = data && data.signed_count;
                const total = data && data.total_days;
                const validCount = function(value) {
                    return (typeof value === 'number' ||
                        (typeof value === 'string' && /^\d+$/.test(value))) &&
                        Number.isSafeInteger(Number(value)) && Number(value) >= 0;
                };
                if (!data || typeof data.today_signed !== 'boolean' || !Array.isArray(data.days) ||
                    !validCount(count) || !validCount(total)) {
                    throw new Error('invalid_record');
                }
                return {
                    signed: data.today_signed,
                    claimable: !data.today_signed && Math.min(count, total) < data.days.length
                };
            };
            const readRecord = async function() {
                const data = await request('$SIGN_STATUS_URL');
                if (!data) throw new Error('invalid_record');
                const limited = data.limited;
                const limitedTrack = limited &&
                    Object.prototype.hasOwnProperty.call(limited, 'detail') ? limited.detail : limited;
                return {
                    normal: track(data.normal || data),
                    limited: limitedTrack == null ? null : track(limitedTrack)
                };
            };
            const run = async function() {
                const before = await readRecord();
                if (!before.normal.claimable && !before.limited?.claimable) {
                    return '$RESULT_ALREADY_DONE';
                }
                let accepted = false;
                try {
                    await request('$SIGN_IN_URL');
                    accepted = true;
                } catch (error) {
                    if (error.message === 'login_invalid') throw error;
                }
                const after = await readRecord();
                if ((before.normal.claimable && !after.normal.signed) ||
                    (before.limited?.claimable && !after.limited?.signed)) {
                    return '$RESULT_FAILED';
                }
                return accepted ? '$RESULT_SUCCESS' : '$RESULT_ALREADY_DONE';
            };
            run().then(finish, function(error) {
                finish(error.message === 'login_invalid' ? '$RESULT_NOT_LOGGED_IN' : '$RESULT_FAILED');
            });
        })();
        """.trimIndent()
}
