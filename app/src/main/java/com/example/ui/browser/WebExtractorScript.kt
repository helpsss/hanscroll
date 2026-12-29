package com.example.ui.browser

/**
 * Qidian-optimized JavaScript utilities injected into the built-in WebView:
 * 1. Light DOM cleanup hiding intrusive "Open in App" download banners on Qidian mobile.
 * 2. Live rendered chapter extractor returning title, clean Chinese paragraphs,
 *    author/book metadata, and next/previous chapter URLs as JSON.
 */
object WebExtractorScript {

    /**
     * Realistic Android Chrome Mobile User-Agent (removes WebView 'wv' token that often
     * triggers broken redirects or anti-bot gates on Qidian and other Chinese novel sites).
     */
    const val MOBILE_CHROME_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.6478.122 Mobile Safari/537.36"

    /**
     * Suppresses intrusive "Open in App / Continue in Browser" popups, bottom sheets,
     * floating banners, and custom-scheme app-launch prompts on Qidian and Chinese novel sites,
     * without disturbing chapter text, pagination, or login forms.
     */
    val QIDIAN_CLEANUP_JS = """
        (function() {
          try {
            var styleId = 'hanzhi-app-prompt-blocker';
            if (!document.getElementById(styleId)) {
              var style = document.createElement('style');
              style.id = styleId;
              style.textContent = [
                '.download-app, .app-download, .footer-app-btn, .guide-btn-wrap,',
                '.open-app, .top-app-banner, .m-download-bar, .read-app-btn,',
                '.qd-app-guide, .open-app-bar, .app-guide-wrap, .launch-app-banner,',
                '#openApp, #downloadApp, #appBanner, #topAppBanner,',
                '[class*="download-bar"], [class*="openApp"], [class*="open-app"],',
                '[class*="app-guide"], [class*="appGuide"], [class*="download-app"],',
                '[class*="downloadApp"], [class*="launch-app"], [class*="app-banner"] {',
                '  display: none !important;',
                '  visibility: hidden !important;',
                '  pointer-events: none !important;',
                '}',
                'body { padding-bottom: 16px !important; }'
              ].join('\n');
              (document.head || document.documentElement).appendChild(style);
            }

            if (window.__hanzhiPromptBlockerInstalled) {
              if (typeof window.__hanzhiSweepAppPrompts === 'function') {
                window.__hanzhiSweepAppPrompts();
              }
              return;
            }
            window.__hanzhiPromptBlockerInstalled = true;

            // Block programmatic app-store / deep-link popups via window.open
            var origOpen = window.open;
            window.open = function(url) {
              try {
                var u = String(url || '').toLowerCase();
                if (u && (!/^https?:\/\//.test(u) ||
                    u.indexOf('a.app.qq.com') !== -1 ||
                    u.indexOf('download.qidian.com') !== -1 ||
                    u.indexOf('itunes.apple.com') !== -1 ||
                    /\.apk(\?|$)/.test(u))) {
                  return null;
                }
              } catch (e) {}
              return origOpen ? origOpen.apply(this, arguments) : null;
            };

            // Pre-seed common Qidian / web-novel localStorage dismissal flags
            try {
              var nowStr = String(Date.now());
              localStorage.setItem('qd_app_guide_closed', nowStr);
              localStorage.setItem('qidian_download_tip_closed', nowStr);
              localStorage.setItem('hideAppBanner', '1');
              sessionStorage.setItem('qd_app_guide_closed', nowStr);
            } catch (e) {}

            var appPromptRe = /(打开.{0,10}(app|客户端|起点读书|应用)|使用.{0,8}(app|客户端|起点读书)|下载.{0,10}(app|客户端|起点读书)|前往.{0,8}(app|客户端)|app内(打开|阅读|继续|观看|畅读)|在.{0,8}app.{0,6}(打开|阅读)|继续(网页|浏览器|在线|访问|留在)|留在(网页|浏览器)|是否(打开|使用|前往).{0,8}(app|客户端)|去app(看|读|阅读|打开)|立即打开.{0,6}app|安装.{0,8}(app|客户端))/i;
            var stayWebRe = /^(继续(浏览器|网页|在线|访问|留在网页)|留在(网页|浏览器)|网页(继续|阅读)|暂不(打开|下载|安装)|残忍拒绝|以后再说|取消|关闭|跳过|继续阅读)$/;

            function countCjk(str) {
              if (!str) return 0;
              var m = str.match(/[\u4e00-\u9fff\u3400-\u4dbf]/g);
              return m ? m.length : 0;
            }

            function isProtectedContent(el) {
              if (!el || el === document.body || el === document.documentElement) return true;
              var tag = (el.tagName || '').toUpperCase();
              if (tag === 'MAIN' || tag === 'ARTICLE' || tag === 'HTML' || tag === 'BODY') return true;
              if (el.querySelector && el.querySelector('.read-content, #chapter-content, #chaptercontent, .j_readContent')) return true;
              var txt = (el.innerText || el.textContent || '');
              if (countCjk(txt) > 220) return true;
              return false;
            }

            function hideNode(el) {
              if (!el || isProtectedContent(el)) return false;
              el.setAttribute('data-hanzhi-hidden', '1');
              el.style.setProperty('display', 'none', 'important');
              el.style.setProperty('visibility', 'hidden', 'important');
              el.style.setProperty('pointer-events', 'none', 'important');
              return true;
            }

            function unlockScroll() {
              try {
                if (document.body) {
                  document.body.style.overflow = '';
                  document.body.style.position = '';
                  document.body.classList.remove('no-scroll', 'overflow-hidden', 'modal-open', 'lock-scroll');
                }
                if (document.documentElement) {
                  document.documentElement.style.overflow = '';
                  document.documentElement.classList.remove('no-scroll', 'overflow-hidden', 'modal-open');
                }
              } catch (e) {}
            }

            function sweepAppPrompts() {
              try {
                var killedAny = false;
                var candidates = document.querySelectorAll(
                  '[role="dialog"], [aria-modal="true"], dialog, ' +
                  '[class*="modal"], [class*="dialog"], [class*="popup"], [class*="pop-"], ' +
                  '[class*="sheet"], [class*="drawer"], [class*="overlay"], [class*="mask"], ' +
                  '[class*="guide"], [class*="banner"], [class*="download"], [class*="open-app"], [class*="openApp"], ' +
                  'div[style*="fixed"], section[style*="fixed"], aside[style*="fixed"]'
                );

                // Also inspect top-level direct children of body that are fixed overlays
                var extra = [];
                if (document.body && document.body.children) {
                  for (var b = 0; b < document.body.children.length; b++) {
                    var child = document.body.children[b];
                    if (child.getAttribute && child.getAttribute('data-hanzhi-hidden') === '1') continue;
                    try {
                      var cs = window.getComputedStyle(child);
                      if (cs && (cs.position === 'fixed' || cs.position === 'sticky') && parseInt(cs.zIndex || '0', 10) >= 10) {
                        extra.push(child);
                      }
                    } catch (e) {}
                  }
                }

                var all = [];
                for (var i = 0; i < candidates.length; i++) all.push(candidates[i]);
                for (var j = 0; j < extra.length; j++) all.push(extra[j]);

                for (var k = 0; k < all.length; k++) {
                  var el = all[k];
                  if (!el || el.getAttribute('data-hanzhi-hidden') === '1') continue;
                  if (isProtectedContent(el)) continue;

                  var text = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
                  if (!text || text.length > 420) continue;
                  if (!appPromptRe.test(text)) continue;

                  // Never auto-dismiss login or VIP payment modals
                  if (/登录|注册|密码|验证码|充值|订阅本章/.test(text) && !/打开.{0,6}app|继续(网页|浏览器)/i.test(text)) {
                    continue;
                  }

                  // First try clicking a safe "Continue in Browser / Dismiss" button inside the modal
                  var buttons = el.querySelectorAll('button, a, span, div[role="button"]');
                  for (var bi = 0; bi < buttons.length; bi++) {
                    var btn = buttons[bi];
                    var bt = (btn.innerText || btn.textContent || '').replace(/\s+/g, '').trim();
                    if (bt.length >= 2 && bt.length <= 14 && stayWebRe.test(bt)) {
                      var href = (btn.getAttribute('href') || '').toLowerCase();
                      if (!href || href === '#' || href.indexOf('javascript:') === 0) {
                        if (btn.getAttribute('data-hanzhi-clicked') !== '1') {
                          btn.setAttribute('data-hanzhi-clicked', '1');
                          try { btn.click(); } catch (e) {}
                        }
                      }
                      break;
                    }
                  }

                  // Climb to the outermost overlay container if it is also fixed & small
                  var target = el;
                  var p = el.parentElement;
                  while (p && !isProtectedContent(p)) {
                    var pCls = (p.className && typeof p.className === 'string') ? p.className.toLowerCase() : '';
                    var pTextLen = (p.innerText || '').length;
                    if (pTextLen <= 450 && /(modal|dialog|popup|overlay|mask|sheet|guide|banner|download|open-app|openapp)/.test(pCls)) {
                      target = p;
                      p = p.parentElement;
                    } else {
                      break;
                    }
                  }

                  if (hideNode(target)) {
                    killedAny = true;
                  }
                }

                // If we killed a modal, also clear orphaned full-screen fixed backdrop masks
                if (killedAny) {
                  var masks = document.querySelectorAll('[class*="mask"], [class*="backdrop"], [class*="overlay"]');
                  for (var mi = 0; mi < masks.length; mi++) {
                    var m = masks[mi];
                    if (isProtectedContent(m)) continue;
                    var mt = (m.innerText || '').trim();
                    if (mt.length === 0) {
                      try {
                        var mcs = window.getComputedStyle(m);
                        if (mcs && mcs.position === 'fixed') {
                          hideNode(m);
                        }
                      } catch (e) {}
                    }
                  }
                  unlockScroll();
                }
              } catch (e) {}
            }

            window.__hanzhiSweepAppPrompts = sweepAppPrompts;
            sweepAppPrompts();
            setTimeout(sweepAppPrompts, 250);
            setTimeout(sweepAppPrompts, 800);
            setTimeout(sweepAppPrompts, 1600);

            var sweepTimer = null;
            var observer = new MutationObserver(function() {
              if (sweepTimer) return;
              sweepTimer = setTimeout(function() {
                sweepTimer = null;
                sweepAppPrompts();
              }, 180);
            });
            if (document.documentElement) {
              observer.observe(document.documentElement, { childList: true, subtree: true });
            }
          } catch (e) {}
        })();
    """.trimIndent()

    /**
     * Extracts readable chapter text, title, author, and prev/next chapter URLs directly
     * from the live rendered DOM. Handles Qidian mobile (m.qidian.com), Qidian desktop
     * (www.qidian.com / vipreader.qidian.com), and falls back to CJK-density detection
     * for any other Chinese web-novel or article site.
     */
    val EXTRACT_CHAPTER_JS = """
        (function() {
          function countCjk(str) {
            if (!str) return 0;
            var m = str.match(/[\u4e00-\u9fff\u3400-\u4dbf]/g);
            return m ? m.length : 0;
          }

          function cleanText(s) {
            return (s || '').replace(/\u00a0/g, ' ').replace(/[ \t]+/g, ' ').trim();
          }

          function absUrl(href) {
            if (!href) return '';
            if (href.indexOf('javascript:') === 0 || href === '#') return '';
            try {
              return new URL(href, window.location.href).href;
            } catch (e) {
              return '';
            }
          }

          var toneVowelRe = /[āáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜĀÁǍÀĒÉĚÈĪÍǏÌŌÓǑÒŪÚǓÙǕǗǙǛ]/;
          var noiseSelectorList = [
            'script', 'style', 'noscript', 'iframe', 'svg', 'button',
            'nav', 'footer', 'aside', 'form', 'input', 'select', 'audio', 'video', 'canvas',
            'rt', 'rp',
            '.admire-wrap', '.guide-btn-wrap', '.review-count', '.chapter-control',
            '.read-hint', '.app-download', '.download-app', '.download-bar',
            '.comment-wrap', '.chapter-review', '.author-say', '.j_authorSay',
            '.read-section-foot', '.chapter-footer', '.book-ad', '.ad-wrap',
            '.review', '.paragraph-review', '[class*="review-num"]', '[class*="comment"]',
            '[class*="promo"]', '[class*="banner"]', '[class*="activity"]', '[class*="guide"]',
            '[class*="advert"]', '[class*="ad-"]', '[class*="notice"]', '[class*="toast"]',
            '.pinyin', '.py', '.zhuyin', '.bopomofo', '.ruby-text', '.word-pinyin', '.word-py',
            '[class*="pinyin"]', '[class*="zhuyin"]', '[class*="bopomofo"]',
            '.tooltip', '.tooltiptext', '.popover', '.popup', '.dict-popup', '.hover-def',
            '[class*="tooltip"]', '[class*="popover"]', '[class*="audio"]', '[class*="player"]',
            '.mejs-container', '[class*="quiz"]', '[class*="vocab-list"]', '[class*="script-toggle"]',
            '[hidden]', '[aria-hidden="true"]'
          ];
          var noiseSelectorJoined = noiseSelectorList.join(',');

          var tradClassRe = /(^|[\s_-])(trad|traditional|hant|zh-hant|zh-tw|zh-hk|tc|ft|big5)($|[\s_-])/i;
          var simpClassRe = /(^|[\s_-])(simp|simplified|hans|zh-hans|zh-cn|sc|jt)($|[\s_-])/i;
          var tradLangRe = /^(zh-hant|zh-tw|zh-hk|zh-mo)$/i;
          var simpLangRe = /^(zh-hans|zh-cn|zh-sg)$/i;

          function isPureTonePinyinText(s) {
            var t = cleanText(s);
            if (!t || t.length > 48) return false;
            if (countCjk(t) > 0) return false;
            return toneVowelRe.test(t) && /^[A-Za-zāáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜĀÁǍÀĒÉĚÈĪÍǏÌŌÓǑÒŪÚǓÙǕǗǙǛüÜvV'\-\s·.,!?;:()]+$/.test(t);
          }

          function isLiveElementHidden(el) {
            try {
              if (el.hasAttribute('hidden')) return true;
              if (el.getAttribute('aria-hidden') === 'true') return true;
              var cs = window.getComputedStyle(el);
              if (!cs) return false;
              if (cs.display === 'none' || cs.visibility === 'hidden') return true;
              if (parseFloat(cs.opacity || '1') === 0) return true;
              var fs = parseFloat(cs.fontSize || '16');
              if (!isNaN(fs) && fs === 0) return true;
            } catch (e) {}
            return false;
          }

          function cloneVisibleClean(node, containerHasSimplified) {
            if (!node) return null;
            if (node.nodeType === 3) {
              return document.createTextNode(node.nodeValue || '');
            }
            if (node.nodeType !== 1) return null;
            var tag = (node.tagName || '').toUpperCase();
            if (tag === 'RT' || tag === 'RP' || tag === 'SCRIPT' || tag === 'STYLE' ||
                tag === 'NOSCRIPT' || tag === 'IFRAME' || tag === 'SVG' || tag === 'BUTTON' ||
                tag === 'NAV' || tag === 'FOOTER' || tag === 'ASIDE' || tag === 'FORM' ||
                tag === 'INPUT' || tag === 'SELECT' || tag === 'AUDIO' || tag === 'VIDEO' ||
                tag === 'CANVAS') {
              return null;
            }
            try {
              if (node.matches && node.matches(noiseSelectorJoined)) return null;
            } catch (e) {}
            if (isLiveElementHidden(node)) return null;

            var cls = (node.className && typeof node.className === 'string') ? node.className : '';
            var lang = node.getAttribute ? (node.getAttribute('lang') || '') : '';
            if (containerHasSimplified && (tradClassRe.test(cls) || tradLangRe.test(lang))) {
              return null;
            }

            // Detect inline graded-reader word wrappers that hold Simplified + Traditional + Pinyin siblings
            // (e.g., Mandarin Bean's word spans) even when CSS classes are obfuscated.
            var elemChildren = [];
            for (var ec = 0; ec < node.childNodes.length; ec++) {
              var ch = node.childNodes[ec];
              if (ch.nodeType === 1 && !isLiveElementHidden(ch)) {
                var cTag = (ch.tagName || '').toUpperCase();
                if (cTag !== 'RT' && cTag !== 'RP') elemChildren.push(ch);
              }
            }
            if ((tag === 'SPAN' || tag === 'A' || tag === 'RUBY') && elemChildren.length >= 2 && elemChildren.length <= 4) {
              var childTexts = elemChildren.map(function(c) { return cleanText(c.innerText || c.textContent || ''); });
              var hasPinyinSibling = childTexts.some(isPureTonePinyinText);
              var cjkSiblings = [];
              for (var ci = 0; ci < elemChildren.length; ci++) {
                if (countCjk(childTexts[ci]) > 0 && countCjk(childTexts[ci]) <= 8) {
                  cjkSiblings.push({ el: elemChildren[ci], text: childTexts[ci] });
                }
              }
              if (hasPinyinSibling && cjkSiblings.length >= 1) {
                // Keep only the Simplified (first, non-spaced) CJK child and drop Traditional & Pinyin siblings
                var chosen = cjkSiblings[0].el;
                for (var sIdx = 0; sIdx < cjkSiblings.length; sIdx++) {
                  var candidateCls = (cjkSiblings[sIdx].el.className && typeof cjkSiblings[sIdx].el.className === 'string') ? cjkSiblings[sIdx].el.className : '';
                  var candidateLang = cjkSiblings[sIdx].el.getAttribute ? (cjkSiblings[sIdx].el.getAttribute('lang') || '') : '';
                  if (simpClassRe.test(candidateCls) || simpLangRe.test(candidateLang)) {
                    chosen = cjkSiblings[sIdx].el;
                    break;
                  }
                }
                return cloneVisibleClean(chosen, true);
              }
            }

            // Drop standalone leaf elements containing pure tone-marked pinyin (no CJK)
            if (elemChildren.length === 0 && (tag === 'SPAN' || tag === 'SUP' || tag === 'SMALL' || tag === 'I' || tag === 'EM')) {
              var leafTxt = node.innerText || node.textContent || '';
              if (isPureTonePinyinText(leafTxt)) return null;
            }

            var clone = node.cloneNode(false);
            for (var i = 0; i < node.childNodes.length; i++) {
              var cleanedChild = cloneVisibleClean(node.childNodes[i], containerHasSimplified);
              if (cleanedChild) clone.appendChild(cleanedChild);
            }
            return clone;
          }

          function detectHasSimplifiedMarkup(el) {
            try {
              var nodes = el.querySelectorAll('[class], [lang]');
              for (var i = 0; i < nodes.length && i < 600; i++) {
                var n = nodes[i];
                var cls = (n.className && typeof n.className === 'string') ? n.className : '';
                var lang = n.getAttribute('lang') || '';
                if (simpClassRe.test(cls) || simpLangRe.test(lang)) return true;
              }
            } catch (e) {}
            return false;
          }

          function stripInlineNoise(text) {
            if (!text) return '';
            // If a line leaks repeated CJK + optional trad + tone-marked pinyin tuples (e.g. "今年 今年jīn nián"),
            // collapse each tuple back to just the Simplified CJK token.
            var toneCount = (text.match(/[āáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜ]/g) || []).length;
            if (toneCount >= 3 && countCjk(text) >= 6) {
              var cleaned = text.replace(/([\u4e00-\u9fff]{1,6})\s+(?:[\u4e00-\u9fff]\s*){1,6}\s*[A-Za-zāáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜüv'\-]+(?:\s+[A-Za-zāáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜüv'\-]+){0,5}/g, '$1');
              cleaned = cleaned.replace(/([\u4e00-\u9fff]{1,6})\s*[A-Za-zāáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜüv'\-]+(?:\s+[A-Za-zāáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜüv'\-]+){0,5}/g, '$1');
              // Only accept if tone marks were actually removed while keeping CJK
              if (countCjk(cleaned) >= 4 && !toneVowelRe.test(cleaned)) {
                text = cleaned;
              }
            }
            return cleanText(text);
          }

          var promoTextRe = /(下载起点|打开\s*App|起点读书|顿悟.*仙法|百本好书|全订称号|限时领取|立即查看|扫码下载|客户端看书)/i;

          function pushUniquePara(paras, text) {
            if (!text || text.length < 2) return;
            if (text.length <= 50 && promoTextRe.test(text)) return;
            var norm = text.replace(/\s+/g, '');
            if (!norm) return;
            if (paras.length > 0 && paras[paras.length - 1].replace(/\s+/g, '') === norm) return;
            paras.push(text);
          }

          function extractParagraphsFromElement(el) {
            var hasSimp = detectHasSimplifiedMarkup(el);
            var clone = cloneVisibleClean(el, hasSimp);
            if (!clone) return [];
            var paras = [];
            var rawNodes = Array.prototype.slice.call(clone.querySelectorAll('p, .content-text, .read-paragraph'));
            // Avoid double-extraction when .read-paragraph wraps <p> or <p> wraps .content-text:
            // keep only leaf matched nodes that do not contain another matched node.
            var leafNodes = rawNodes.filter(function(node) {
              return !node.querySelector('p, .content-text, .read-paragraph');
            });
            if (leafNodes.length >= 2) {
              leafNodes.forEach(function(p) {
                p.querySelectorAll('.review-count, .para-comment, sup, i.review-icon, [class*="review"], [class*="comment"], rt, rp').forEach(function(n) { n.remove(); });
                var t = stripInlineNoise(cleanText(p.textContent || p.innerText || ''));
                if (countCjk(t) >= 1) pushUniquePara(paras, t);
              });
            }
            if (paras.length < 2) {
              var raw = (clone.innerText || clone.textContent || '');
              raw.split(/\n+/).forEach(function(line) {
                var t = stripInlineNoise(cleanText(line));
                if (t.length >= 4 && countCjk(t) >= 1) pushUniquePara(paras, t);
              });
            }
            return paras;
          }

          var host = (window.location.hostname || '').toLowerCase();
          var isQidian = host.indexOf('qidian.com') !== -1;

          // 1. Prioritize Qidian, graded-reader (WordPress), and common Chinese web-novel containers
          var containerSelectors = isQidian ? [
            '.read-content',
            'main.content',
            '.j_readContent',
            '#chapter-content',
            '[class*="readContent"]',
            '[class*="chapter-content"]',
            '.chapter-section',
            'section.read-section',
            'main',
            'article'
          ] : [
            '.entry-content',
            '.post-content',
            '.lesson-content',
            '.story-content',
            '#chaptercontent',
            '#content',
            '.read-content',
            '.chapter-content',
            '.article-content',
            '.contson',
            'article',
            'main',
            '#nr1',
            '.txtnav',
            '.content'
          ];

          var bestEl = null;
          var bestCjk = 0;

          for (var i = 0; i < containerSelectors.length; i++) {
            var els = document.querySelectorAll(containerSelectors[i]);
            for (var j = 0; j < els.length; j++) {
              var c = countCjk(els[j].innerText || els[j].textContent || '');
              if (c > bestCjk && c >= 40) {
                bestCjk = c;
                bestEl = els[j];
              }
            }
            if (bestEl && bestCjk >= 120) break;
          }

          // 2. Fallback: pick the deepest container with strong CJK paragraph density
          if (!bestEl) {
            var candidates = document.querySelectorAll('section, div, article');
            var fallbackScore = 0;
            candidates.forEach(function(el) {
              var pCount = el.querySelectorAll(':scope > p').length;
              if (pCount < 2) return;
              var text = el.innerText || '';
              var cjk = countCjk(text);
              if (cjk < 80) return;
              var score = cjk * (1 + Math.min(pCount, 30) * 0.05);
              if (el.children.length > 150) score *= 0.4;
              if (score > fallbackScore) {
                fallbackScore = score;
                bestEl = el;
              }
            });
          }

          var paragraphs = bestEl ? extractParagraphsFromElement(bestEl) : [];
          var body = paragraphs.join('\n\n');
          var bodyCjk = countCjk(body);

          function sanitizeChapterTitleText(raw) {
            var s = cleanText(raw);
            if (!s) return '';
            s = s.replace(/\s+\d{1,5}$/, '').trim();
            s = s.replace(/([\u4e00-\u9fff）)])\d{1,4}$/, function(m, prev) {
              return /[第卷部篇集册回章节话年月日]/.test(prev) ? m : prev;
            }).trim();
            return s;
          }

          function readCleanTitleNode(node) {
            if (!node) return '';
            var c = node.cloneNode(true);
            c.querySelectorAll('.review-count, .comment-count, [class*="review"], [class*="comment"], sup, i, small, button, a').forEach(function(n) { n.remove(); });
            return sanitizeChapterTitleText(c.innerText || c.textContent || '');
          }

          var qidianBookId = '';
          var qidianChapterId = '';
          var qidianHost = host.indexOf('www.qidian.com') !== -1 ? 'https://www.qidian.com' : 'https://m.qidian.com';
          if (isQidian) {
            var qPathMatch = window.location.pathname.match(/\/chapter\/(\d+)\/(\d+)/);
            if (qPathMatch) {
              qidianBookId = qPathMatch[1];
              qidianChapterId = qPathMatch[2];
            } else {
              var qBookMatch = window.location.pathname.match(/\/book\/(\d+)/);
              if (qBookMatch) qidianBookId = qBookMatch[1];
            }
          }

          // 3. Extract chapter title (Qidian chapter metadata -> dedicated chapter heading -> document.title -> generic heading)
          var chapterTitle = '';
          if (isQidian) {
            try {
              if (window.g_data && window.g_data.chapter && window.g_data.chapter.cName) {
                chapterTitle = sanitizeChapterTitleText(window.g_data.chapter.cName);
              }
            } catch (e) {}
          }
          var titleSelectors = isQidian
            ? ['.j_chapterName', 'h1.title', '.chapter-title', 'h3.j_chapterName', '.read-section h3', '.read-section h1']
            : ['h1', '.chapter-title', '.title', 'h2'];
          if (!chapterTitle) {
            for (var tIdx = 0; tIdx < titleSelectors.length; tIdx++) {
              var node = document.querySelector(titleSelectors[tIdx]);
              if (node) {
                var txt = readCleanTitleNode(node);
                if (txt.length >= 2 && txt.length <= 90) {
                  chapterTitle = txt;
                  break;
                }
              }
            }
          }
          if (!chapterTitle) {
            chapterTitle = sanitizeChapterTitleText((document.title || '').split(/[|_]|\s+[-–—]\s+/)[0]);
          }
          if (!chapterTitle) {
            var fallbackH = document.querySelector('h1, h2');
            if (fallbackH) {
              var hTxt = readCleanTitleNode(fallbackH);
              if (hTxt.length >= 2 && hTxt.length <= 90) chapterTitle = hTxt;
            }
          }

          // 4. Extract book / author subtitle reliably (avoiding volume names & recommendation cards)
          var author = '';
          var authorEl = document.querySelector('.writer, .author, .book-author, a.writer, [class*="author-name"]');
          if (authorEl) {
            author = cleanText(authorEl.innerText || authorEl.textContent).slice(0, 40);
          }

          var bookTitle = '';
          if (isQidian) {
            try {
              if (window.g_data && window.g_data.bookInfo && window.g_data.bookInfo.bookName) {
                bookTitle = cleanText(window.g_data.bookInfo.bookName).replace(/[《》]/g, '').slice(0, 60);
              }
            } catch (e) {}
            if (!bookTitle && qidianBookId) {
              var qBookLink = document.querySelector('a[href*="/book/' + qidianBookId + '"]');
              if (qBookLink) {
                var qLinkTxt = cleanText(qBookLink.innerText || qBookLink.textContent).replace(/[《》]/g, '');
                if (qLinkTxt.length >= 2 && qLinkTxt.length <= 40 && !/(目录|书页|详情|主页|简介)/.test(qLinkTxt)) {
                  bookTitle = qLinkTxt;
                }
              }
            }
          }
          if (!bookTitle) {
            var docTitle = document.title || '';
            var guillemet = docTitle.match(/《([^《》]{1,40})》/);
            if (guillemet && guillemet[1]) {
              bookTitle = cleanText(guillemet[1]);
            } else {
              var parts = docTitle.split(/[|_]|\s+[-–—]\s+/).map(cleanText).filter(function(p) {
                return p.length >= 2 &&
                  !/(起点|手机|小说|免费|阅读|在线|全文|最新|章节|目录|mandarin\s*bean|hsk\s*reading|study\s*cli|chinese\s*reading\s*practice|chinese\s*graded\s*reader|gushi365)/i.test(p);
              });
              if (parts.length >= 2) {
                var alt = parts[0] === chapterTitle ? parts[1] : parts[0];
                if (alt && alt !== chapterTitle && alt.length <= 45) bookTitle = alt;
              }
            }
          }
          if (!bookTitle) {
            var bookEl = document.querySelector('.book-title, .info h1 a, #bookName, .chapter-book-name, a.book-name, .crumb a[href*="/book/"]');
            if (bookEl) {
              var bTxt = cleanText(bookEl.innerText || bookEl.textContent).replace(/[《》]/g, '').slice(0, 60);
              if (bTxt.length >= 2 && bTxt !== chapterTitle) bookTitle = bTxt;
            }
          }

          // 5. Find next / previous chapter links & cover URL — Qidian-first deep extraction + general fallback
          var nextUrl = '';
          var prevUrl = '';
          var catalogUrl = '';
          var coverUrl = '';

          if (isQidian && qidianBookId) {
            catalogUrl = qidianHost + '/book/' + qidianBookId + (qidianHost.indexOf('m.qidian.com') !== -1 ? '/catalog/' : '/#Catalog');
            // Deterministic official Qidian cover FIRST so SSR recommendation lists can never hijack coverUrl
            coverUrl = 'https://bookcover.yuewen.com/qdbimg/349573/' + qidianBookId + '/180';
          }

          function qidianChapterUrl(rawId) {
            if (!qidianBookId || !rawId) return '';
            var idStr = String(rawId).trim();
            if (!/^\d{4,}$/.test(idStr)) return '';
            if (idStr === '0' || idStr === '-1' || idStr === qidianChapterId) return '';
            return qidianHost + '/chapter/' + qidianBookId + '/' + idStr + '/';
          }

          var skipJsonSubtreeRe = /(recommend|guess|related|rank|hotbook|banner|advert|authorbook|otherbook|similar|adlist|comment|review|volume)/i;

          function extractQidianJsonIds(obj, depth) {
            if (!obj || typeof obj !== 'object' || depth > 7) return;
            try {
              var keys = Object.keys(obj);
              for (var i = 0; i < keys.length; i++) {
                var key = keys[i];
                var lk = key.toLowerCase();
                if (skipJsonSubtreeRe.test(lk)) continue;
                var val = obj[key];
                if (!chapterTitle && (lk === 'chaptername' || lk === 'cname') && typeof val === 'string' && val.trim().length >= 2 && val.trim().length <= 90) {
                  chapterTitle = sanitizeChapterTitleText(val);
                }
                if (!nextUrl && (lk === 'nextchapterurl' || lk === 'nexturl' || lk === 'next_url') && typeof val === 'string' && val.length > 2) {
                  var nu = absUrl(val);
                  if (nu && nu !== window.location.href) nextUrl = nu;
                }
                if (!prevUrl && (lk === 'prevchapterurl' || lk === 'prevurl' || lk === 'prev_url') && typeof val === 'string' && val.length > 2) {
                  var pu = absUrl(val);
                  if (pu && pu !== window.location.href) prevUrl = pu;
                }
                if (!nextUrl && (lk === 'next' || lk === 'nextid' || lk === 'nextcid' || lk === 'nextchapterid' || lk === 'next_chapter_id')) {
                  if (typeof val === 'number' || typeof val === 'string') {
                    var qnu = qidianChapterUrl(val);
                    if (qnu) nextUrl = qnu;
                  }
                }
                if (!prevUrl && (lk === 'prev' || lk === 'previd' || lk === 'prevcid' || lk === 'prevchapterid' || lk === 'prev_chapter_id')) {
                  if (typeof val === 'number' || typeof val === 'string') {
                    var qpu = qidianChapterUrl(val);
                    if (qpu) prevUrl = qpu;
                  }
                }
                if (!bookTitle && (lk === 'bookname' || lk === 'booktitle' || lk === 'novelname') && typeof val === 'string' && val.trim().length >= 2 && val.trim().length <= 60) {
                  bookTitle = cleanText(val).replace(/[《》]/g, '');
                }
                if (!coverUrl && (lk === 'bookcover' || lk === 'coverurl' || lk === 'bookimg' || lk === 'coverimg') && typeof val === 'string' && val.trim().length > 6) {
                  var cu = absUrl(val.trim());
                  if (cu && /^https?:\/\//i.test(cu)) coverUrl = cu;
                }
                if (val && typeof val === 'object' && (!nextUrl || !prevUrl || !bookTitle || !coverUrl || !chapterTitle)) {
                  extractQidianJsonIds(val, depth + 1);
                }
              }
            } catch (e) {}
          }

          // 5a. Qidian live JS state objects & SSR JSON script tags
          if (isQidian) {
            try { if (window.g_data && window.g_data.chapter) extractQidianJsonIds(window.g_data.chapter, 0); } catch (e) {}
            try { if (window.g_data && window.g_data.bookInfo) extractQidianJsonIds(window.g_data.bookInfo, 0); } catch (e) {}
            try { if (window.__INITIAL_STATE__) extractQidianJsonIds(window.__INITIAL_STATE__, 0); } catch (e) {}
            try { if (window.__NEXT_DATA__) extractQidianJsonIds(window.__NEXT_DATA__, 0); } catch (e) {}
            try { if (window.__NUXT__) extractQidianJsonIds(window.__NUXT__, 0); } catch (e) {}

            var ssrIds = ['vite-plugin-ssr_pageContext', '__NEXT_DATA__', '__INITIAL_STATE__'];
            for (var si = 0; si < ssrIds.length && (!nextUrl || !prevUrl || !bookTitle); si++) {
              var ssrEl = document.getElementById(ssrIds[si]);
              if (ssrEl && ssrEl.textContent) {
                try {
                  extractQidianJsonIds(JSON.parse(ssrEl.textContent), 0);
                } catch (e) {}
              }
            }

            // Fallback regex scan over inline scripts on Qidian for chapter IDs / URLs
            if ((!nextUrl || !prevUrl) && qidianBookId) {
              var scripts = document.querySelectorAll('script:not([src])');
              for (var sc = 0; sc < scripts.length && (!nextUrl || !prevUrl); sc++) {
                var txt = scripts[sc].textContent || '';
                if (txt.length < 20 || txt.indexOf('next') === -1 && txt.indexOf('prev') === -1) continue;
                if (!nextUrl) {
                  var nm = txt.match(/["']?(?:nextChapterUrl|nextUrl)["']?\s*[:=]\s*["']([^"']+)["']/i);
                  if (nm && nm[1]) {
                    var parsedNu = absUrl(nm[1].replace(/\\u002F/gi, '/').replace(/\\\//g, '/'));
                    if (parsedNu && parsedNu !== window.location.href) nextUrl = parsedNu;
                  }
                }
                if (!nextUrl) {
                  var nIdM = txt.match(/["']?(?:nextChapterId|nextCid|nextId|next)["']?\s*[:=]\s*["']?(\d{5,})["']?/);
                  if (nIdM && nIdM[1]) nextUrl = qidianChapterUrl(nIdM[1]);
                }
                if (!prevUrl) {
                  var pm = txt.match(/["']?(?:prevChapterUrl|prevUrl)["']?\s*[:=]\s*["']([^"']+)["']/i);
                  if (pm && pm[1]) {
                    var parsedPu = absUrl(pm[1].replace(/\\u002F/gi, '/').replace(/\\\//g, '/'));
                    if (parsedPu && parsedPu !== window.location.href) prevUrl = parsedPu;
                  }
                }
                if (!prevUrl) {
                  var pIdM = txt.match(/["']?(?:prevChapterId|prevCid|prevId|prev)["']?\s*[:=]\s*["']?(\d{5,})["']?/);
                  if (pIdM && pIdM[1]) prevUrl = qidianChapterUrl(pIdM[1]);
                }
              }
            }

            // Explicit Qidian DOM IDs / data attributes
            if (!nextUrl) {
              var qNextEl = document.querySelector('#j_chapterNext, .j_chapterNext, a[data-eid="qd_R109"], [data-nid], .jsNext');
              if (qNextEl) {
                nextUrl = absUrl(qNextEl.getAttribute('href') || qNextEl.getAttribute('data-url') || qNextEl.getAttribute('data-href') || '') ||
                  qidianChapterUrl(qNextEl.getAttribute('data-nid') || qNextEl.getAttribute('data-next') || qNextEl.getAttribute('data-chapter-id') || '');
              }
            }
            if (!prevUrl) {
              var qPrevEl = document.querySelector('#j_chapterPrev, .j_chapterPrev, a[data-eid="qd_R107"], [data-pid], .jsPrev');
              if (qPrevEl) {
                prevUrl = absUrl(qPrevEl.getAttribute('href') || qPrevEl.getAttribute('data-url') || qPrevEl.getAttribute('data-href') || '') ||
                  qidianChapterUrl(qPrevEl.getAttribute('data-pid') || qPrevEl.getAttribute('data-prev') || qPrevEl.getAttribute('data-chapter-id') || '');
              }
            }
          }

          function checkCandidateUrl(el) {
            if (!el) return '';
            var href = el.getAttribute('href') || '';
            var u = absUrl(href);
            if (u) return u;
            var dataUrl = el.getAttribute('data-url') || el.getAttribute('data-href') || '';
            u = absUrl(dataUrl);
            if (u) return u;
            if (isQidian && qidianBookId) {
              var dataId = el.getAttribute('data-nid') || el.getAttribute('data-pid') ||
                el.getAttribute('data-next') || el.getAttribute('data-prev') ||
                el.getAttribute('data-cid') || el.getAttribute('data-chapter-id') || '';
              var qu = qidianChapterUrl(dataId);
              if (qu) return qu;
            }
            var onclick = el.getAttribute('onclick') || '';
            var m = onclick.match(/(?:location\.href|window\.location|open)\s*=\s*['"]([^'"]+)['"]/) ||
                    onclick.match(/open\(\s*['"]([^'"]+)['"]/);
            if (m && m[1]) return absUrl(m[1]);
            return '';
          }

          // 5b. <link rel="next|prev"> metadata
          if (!nextUrl) {
            var metaNext = document.querySelector('link[rel="next"]');
            if (metaNext) nextUrl = absUrl(metaNext.getAttribute('href'));
          }
          if (!prevUrl) {
            var metaPrev = document.querySelector('link[rel="prev"]');
            if (metaPrev) prevUrl = absUrl(metaPrev.getAttribute('href'));
          }

          // 5c. Scan all links, buttons, and data-attribute elements
          var nextLabelRe = /(下一章|下章|下一节|下一回|下一页|下页|继续阅读|next\s*chapter|^next$|^→$)/i;
          var prevLabelRe = /(上一章|上章|上一节|上一回|上一页|上页|prev(?:ious)?\s*chapter|^prev$|^←$)/i;
          var catalogLabelRe = /(^目录$|章节目录|返回目录|^书目$|^contents$|^catalog$|^chapters$)/i;
          var nextClassRe = /chapterNext|j_chapterNext|btnNext|next[-_]?chapter|pb[-_]?next|pt[-_]?next|page[-_]?next|link[-_]?next|read[-_]?next|foot[-_]?next|a[-_]?next|jsNext/i;
          var prevClassRe = /chapterPrev|j_chapterPrev|btnPrev|prev[-_]?chapter|pb[-_]?prev|pt[-_]?prev|page[-_]?prev|link[-_]?prev|read[-_]?prev|foot[-_]?prev|a[-_]?prev|jsPrev/i;
          var catalogClassRe = /catalog|chapter[-_]?list|j_chapterList|book[-_]?catalog|btnCatalog|directory|toc/i;

          var interactables = document.querySelectorAll('a, button, [role="button"], [data-url], [data-href], [data-nid], [data-pid]');
          for (var k = 0; k < interactables.length; k++) {
            var a = interactables[k];
            var label = cleanText(a.innerText || a.textContent || a.getAttribute('aria-label') || a.getAttribute('title') || '');
            if (label.length > 30) continue;
            var cls = (a.className && typeof a.className === 'string' ? a.className : '') + ' ' + (a.id || '') + ' ' + (a.getAttribute('rel') || '');
            var candidate = checkCandidateUrl(a);
            if (!candidate) continue;

            if (!nextUrl && (nextLabelRe.test(label) || nextClassRe.test(cls))) {
              nextUrl = candidate;
            }
            if (!prevUrl && (prevLabelRe.test(label) || prevClassRe.test(cls))) {
              prevUrl = candidate;
            }
            if (!catalogUrl && (
              catalogLabelRe.test(label) ||
              (catalogClassRe.test(cls) && /book|catalog|list|index|chap/i.test(candidate))
            )) {
              catalogUrl = candidate;
            }
          }

          // Avoid falsely treating the same URL or non-chapter home/book/catalog URL as next/prev
          function isValidAdjacentChapterUrl(u) {
            if (!u) return false;
            var normU = u.replace(/#.*$/, '').replace(/\/+$/, '');
            var normCur = window.location.href.replace(/#.*$/, '').replace(/\/+$/, '');
            if (normU === normCur) return false;
            if (isQidian) {
              // On Qidian, chapter URLs MUST be /chapter/<bookId>/<chapterId>, never /book/<bookId> catalog/info pages
              return /\/chapter\/\d+\/\d+/.test(normU);
            }
            if (/\/(catalog|index|dir|contents?)\/?$/i.test(normU)) return false;
            return true;
          }
          if (!isValidAdjacentChapterUrl(nextUrl)) nextUrl = '';
          if (!isValidAdjacentChapterUrl(prevUrl)) prevUrl = '';

          // Detect locked / VIP paywall hint on Qidian
          var isVipLocked = false;
          if (isQidian && bodyCjk < 300) {
            var fullText = (document.body && document.body.innerText) ? document.body.innerText : '';
            if (fullText.indexOf('订阅本章') !== -1 || fullText.indexOf('VIP章节') !== -1 || fullText.indexOf('开通会员') !== -1) {
              isVipLocked = true;
            }
          }

          // 6. Extract real book cover image URL (Qidian CDN / OpenGraph / cover <img>)
          function isLikelyCoverUrl(u) {
            if (!u || !/^https?:\/\//i.test(u)) return false;
            var lu = u.toLowerCase();
            if (lu.indexOf('data:') === 0 || lu.indexOf('favicon') !== -1 || lu.indexOf('logo') !== -1 || lu.indexOf('avatar') !== -1 || lu.indexOf('qrcode') !== -1) return false;
            return true;
          }
          if (!coverUrl && isQidian && qidianBookId) {
            coverUrl = 'https://bookcover.yuewen.com/qdbimg/349573/' + qidianBookId + '/180';
          }
          if (!coverUrl) {
            var metaCoverSelectors = [
              'meta[property="og:image"]',
              'meta[name="og:image"]',
              'meta[name="twitter:image"]',
              'meta[property="og:novel:image"]'
            ];
            for (var mc = 0; mc < metaCoverSelectors.length && !coverUrl; mc++) {
              var mNode = document.querySelector(metaCoverSelectors[mc]);
              var mUrl = mNode ? absUrl(mNode.getAttribute('content') || '') : '';
              if (isLikelyCoverUrl(mUrl)) coverUrl = mUrl;
            }
          }
          if (!coverUrl) {
            var imgSelectors = [
              '.book-cover img', '.book-img img', '#fmimg img', '.cover img',
              '[class*="bookCover"] img', '[class*="book-cover"] img', 'img[class*="cover"]'
            ];
            for (var ic = 0; ic < imgSelectors.length && !coverUrl; ic++) {
              var img = document.querySelector(imgSelectors[ic]);
              if (!img) continue;
              var rawSrc = img.getAttribute('data-original') || img.getAttribute('data-src') || img.getAttribute('src') || '';
              var iUrl = absUrl(rawSrc);
              if (isLikelyCoverUrl(iUrl)) coverUrl = iUrl;
            }
          }

          return JSON.stringify({
            title: chapterTitle || 'Web Chapter',
            bookTitle: bookTitle,
            author: author,
            coverUrl: coverUrl,
            body: body,
            cjkCount: bodyCjk,
            sourceUrl: window.location.href,
            nextChapterUrl: nextUrl,
            prevChapterUrl: prevUrl,
            catalogUrl: catalogUrl,
            isVipLocked: isVipLocked
          });
        })();
    """.trimIndent()

    /**
     * Extracts series metadata and ordered chapter links from Qidian book/catalog pages
     * or general Chinese web-novel table-of-contents pages.
     */
    val EXTRACT_SERIES_JS = """
        (function() {
          function cleanText(s) {
            return (s || '').replace(/\u00a0/g, ' ').replace(/\s+/g, ' ').trim();
          }

          function absUrl(href) {
            if (!href) return '';
            if (href.indexOf('javascript:') === 0 || href === '#') return '';
            try {
              return new URL(href, window.location.href).href;
            } catch (e) {
              return '';
            }
          }

          var host = (window.location.hostname || '').toLowerCase();
          var isQidian = host.indexOf('qidian.com') !== -1;
          var siteName = isQidian ? 'Qidian' : (host.replace(/^www\./, '').replace(/^m\./, '') || 'Web');

          // 1. Series title
          var titleSelectors = isQidian
            ? ['h1.book-title', '.book-info h1 em', '.book-info h1', '.info h1', 'h2.book-title', 'h1', '.title']
            : ['h1', '.book-title', '.book-info h2', '#info h1', '.detail-title', '.title'];
          var seriesTitle = '';
          for (var i = 0; i < titleSelectors.length; i++) {
            var el = document.querySelector(titleSelectors[i]);
            if (el) {
              var t = cleanText(el.innerText || el.textContent);
              if (t.length >= 1 && t.length <= 60) {
                seriesTitle = t;
                break;
              }
            }
          }
          if (!seriesTitle) {
            seriesTitle = cleanText((document.title || '').split(/[-_|_《》]/)[0] || document.title);
          }

          // 2. Author
          var author = '';
          var authorEl = document.querySelector('.writer, a.writer, .author, [class*="author-name"], .book-info .author, #info p');
          if (authorEl) {
            author = cleanText(authorEl.innerText || authorEl.textContent)
              .replace(/^(作者|作\s*者|著)[:：\s]*/, '')
              .replace(/\s*(著|连载|完本|完结).*$/, '')
              .slice(0, 40);
          }

          // 3. Catalog URL
          var catalogUrl = window.location.href;
          var catLink = document.querySelector('a[href*="/catalog"], a[href*="/dir"], a.catalog-btn');
          if (catLink) {
            var cu = absUrl(catLink.getAttribute('href'));
            if (cu) catalogUrl = cu;
          } else if (isQidian) {
            var qm = window.location.pathname.match(/\/(?:book|chapter)\/(\d+)/);
            if (qm && qm[1]) {
              catalogUrl = 'https://m.qidian.com/book/' + qm[1] + '/catalog/';
            }
          }

          // 4. Collect ordered chapter links
          var chapterContainers = document.querySelectorAll(
            '.chapter-list, .volume-list, .catalog-content, #chapterList, #list, .listmain, ul.cf, .dirlist, .book-chapters, main'
          );
          var linkPool = [];
          if (chapterContainers.length > 0) {
            chapterContainers.forEach(function(c) {
              c.querySelectorAll('a[href]').forEach(function(a) { linkPool.push(a); });
            });
          } else {
            document.querySelectorAll('a[href]').forEach(function(a) { linkPool.push(a); });
          }

          var seen = {};
          var chapters = [];
          var chapterWordRe = /(第\s*[0-9零一二三四五六七八九十百千万两]+\s*[章回节卷集话]|chapter\s*\d+|^\d+[\.、\s]+)/i;
          var chapterUrlRe = /(\/chapter\/|\/read\/|\/\d{4,}\.html|\/\d+\/\d+\.html|chapterid=|\/c\d+)/i;

          for (var j = 0; j < linkPool.length; j++) {
            var link = linkPool[j];
            var href = absUrl(link.getAttribute('href'));
            if (!href || seen[href]) continue;
            var label = cleanText(link.innerText || link.textContent);
            if (label.length < 2 || label.length > 75) continue;
            if (/^(目录|上一章|下一章|首页|书架|登录|注册|下载|客户端|打开App|开始阅读|立即阅读|免费试读)$/i.test(label)) continue;

            var looksLikeChapter = chapterWordRe.test(label) || (chapterUrlRe.test(href) && label.length >= 2);
            if (!looksLikeChapter) continue;

            var isVip = false;
            var rowCls = ((link.className || '') + ' ' + ((link.parentElement && link.parentElement.className) || '')).toLowerCase();
            if (rowCls.indexOf('vip') !== -1 || rowCls.indexOf('lock') !== -1 || link.querySelector('.icon-lock, [class*="lock"], [class*="vip"]')) {
              isVip = true;
            }
            if (href.indexOf('vipreader.qidian.com') !== -1) isVip = true;

            seen[href] = true;
            chapters.push({
              title: label,
              url: href,
              isVip: isVip
            });
            if (chapters.length >= 500) break;
          }

          // 5. Extract real book cover image URL
          var coverUrl = '';
          function isLikelySeriesCover(u) {
            if (!u || !/^https?:\/\//i.test(u)) return false;
            var lu = u.toLowerCase();
            if (lu.indexOf('data:') === 0 || lu.indexOf('favicon') !== -1 || lu.indexOf('logo') !== -1 || lu.indexOf('avatar') !== -1 || lu.indexOf('qrcode') !== -1) return false;
            return true;
          }
          var coverImgs = [
            '.book-img img', '.book-cover img', '#bookImg img', '#fmimg img',
            '[class*="bookCover"] img', '[class*="book-cover"] img', '.cover img', 'img[class*="cover"]'
          ];
          for (var ci = 0; ci < coverImgs.length && !coverUrl; ci++) {
            var cImg = document.querySelector(coverImgs[ci]);
            if (!cImg) continue;
            var cSrc = cImg.getAttribute('data-original') || cImg.getAttribute('data-src') || cImg.getAttribute('src') || '';
            var cAbs = absUrl(cSrc);
            if (isLikelySeriesCover(cAbs)) coverUrl = cAbs;
          }
          if (!coverUrl) {
            var ogImg = document.querySelector('meta[property="og:image"], meta[name="og:image"], meta[name="twitter:image"]');
            var ogUrl = ogImg ? absUrl(ogImg.getAttribute('content') || '') : '';
            if (isLikelySeriesCover(ogUrl)) coverUrl = ogUrl;
          }
          if (!coverUrl && isQidian) {
            var qBookCoverMatch = window.location.pathname.match(/\/(?:book|chapter)\/(\d+)/);
            if (qBookCoverMatch && qBookCoverMatch[1]) {
              coverUrl = 'https://bookcover.yuewen.com/qdbimg/349573/' + qBookCoverMatch[1] + '/180';
            }
          }

          return JSON.stringify({
            seriesTitle: seriesTitle || 'Saved Series',
            author: author,
            siteName: siteName,
            coverUrl: coverUrl,
            sourceUrl: window.location.href,
            catalogUrl: catalogUrl,
            chapters: chapters
          });
        })();
    """.trimIndent()
}
