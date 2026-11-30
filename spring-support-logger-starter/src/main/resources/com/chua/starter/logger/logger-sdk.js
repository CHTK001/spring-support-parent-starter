/**
 * logger-browser-sdk（零依赖 UMD）：浏览器端日志采集与推送。
 *
 * 用法：
 *   <script src="/v2/logger/sdk.js"></script>
 *   <script>
 *     LoggerJS.init({
 *       app: 'my-web-app',        // 应用名，缺省取 location.hostname
 *       level: 'info',            // console 采集下限：debug|info|warn|error
 *       console: true,            // 劫持 console（默认 true）
 *       errors: true,             // 捕获 window.onerror / unhandledrejection（默认 true）
 *       network: true,            // 采集 fetch / XHR 网络失败：HTTP >= 400 或连接失败（默认 true）
 *       resources: true,          // 采集资源加载错误：script / img / link 等（默认 true）
 *       trace: true,              // 每个业务请求单独登记并记录请求 / 响应阶段（默认 true）
 *       sampleRate: 1,            // 采样率 0~1，1 = 全量（默认 1）
 *       ignoreErrors: [],         // 忽略的错误消息：字符串（包含匹配）或正则
 *       beforeSend: null,         // (event) => event | false：返回 false 丢弃该事件
 *       sessionId: ''             // 会话标识，缺省自动生成并写入 sessionStorage
 *     });
 *     LoggerJS.info('页面已就绪');
 *     LoggerJS.error('下单失败', { orderId: 123 });
 *   </script>
 *
 * 推送契约：POST /v2/logger/ingest，体为 {"events":[LoggerEvent...]}；
 * 普通日志事件不携带 traceId；请求级 trace 通过 /trace/register 与 /trace/report 独立登记，
 * 并自动附带 mdc.page（路径 + 查询串）与 mdc.sessionId（会话标识）。
 */
(function (global) {
  'use strict';

  var LEVEL_WEIGHT = { TRACE: 0, DEBUG: 1, INFO: 2, WARN: 3, ERROR: 4 };
  var CONSOLE_LEVEL = { error: 'ERROR', warn: 'WARN', info: 'INFO', log: 'INFO', debug: 'DEBUG' };
  var SEND_TIMEOUT_MS = 5000;

  var config = {
    endpoint: '/v2/logger/ingest',
    app: '',
    instance: 'browser',
    level: 'INFO',
    console: true,
    errors: true,
    network: true,
    resources: true,
    trace: true,
    sampleRate: 1,
    ignoreErrors: [],
    beforeSend: null,
    sessionId: '',
    flushInterval: 3000,
    maxBatch: 20,
    token: '',
    headers: null
  };

  var queue = [];
  var timer = null;
  var flushing = false;
  var installed = false;
  var localBlockedUntil = 0;
  var originalConsole = {};

  function newId() {
    var hex = '0123456789abcdef';
    var out = '';
    for (var i = 0; i < 32; i++) {
      out += hex.charAt(Math.floor(Math.random() * 16));
    }
    return out;
  }

  function minWeight() {
    var lv = String(config.level || 'INFO').toUpperCase();
    return LEVEL_WEIGHT.hasOwnProperty(lv) ? LEVEL_WEIGHT[lv] : LEVEL_WEIGHT.INFO;
  }

  function format(args) {
    var parts = [];
    for (var i = 0; i < args.length; i++) {
      var arg = args[i];
      try {
        if (arg instanceof Error) {
          parts.push(arg.stack || (arg.name + ': ' + arg.message));
        } else if (typeof arg === 'object' && arg !== null) {
          parts.push(JSON.stringify(arg));
        } else {
          parts.push(String(arg));
        }
      } catch (e) {
        parts.push('[unformattable]');
      }
    }
    return parts.join(' ');
  }

  /** 当前页面标识（路径 + 查询串），自动附到 mdc.page */
  function currentPage() {
    try {
      return global.location ? global.location.pathname + global.location.search : '';
    } catch (e) {
      return '';
    }
  }

  /** 会话标识：优先用配置值，否则读写 sessionStorage（不可用时退化为每次新生成） */
  function ensureSessionId() {
    if (config.sessionId) {
      return;
    }
    var key = 'logger-session-id';
    try {
      var stored = global.sessionStorage ? global.sessionStorage.getItem(key) : null;
      config.sessionId = stored || newId();
      if (!stored && global.sessionStorage) {
        global.sessionStorage.setItem(key, config.sessionId);
      }
    } catch (e) {
      config.sessionId = newId();
    }
  }

  /** 采样：sampleRate = 1 全量；0~1 之间按比例随机放行 */
  function sampled() {
    var rate = Number(config.sampleRate);
    if (!isFinite(rate) || rate >= 1) {
      return true;
    }
    return rate > 0 && Math.random() < rate;
  }

  /** 错误消息是否命中忽略清单（字符串包含匹配 / 正则） */
  function isIgnored(message) {
    var list = config.ignoreErrors;
    if (!list || !list.length) {
      return false;
    }
    for (var i = 0; i < list.length; i++) {
      var item = list[i];
      try {
        if (item instanceof RegExp) {
          if (item.test(message)) {
            return true;
          }
        } else if (item && message.indexOf(String(item)) !== -1) {
          return true;
        }
      } catch (e) {
        /* 忽略非法条目 */
      }
    }
    return false;
  }

  function push(event) {
    try {
      if (localBlockedUntil > Date.now()) {
        return;
      }
      if (!event || typeof event !== 'object') {
        return;
      }
      if (!sampled()) {
        return;
      }
      var message = event.message == null ? '' : String(event.message);
      if (isIgnored(message)) {
        return;
      }
      if (typeof config.beforeSend === 'function') {
        var processed = config.beforeSend(event);
        if (!processed) {
          return;
        }
        if (typeof processed === 'object') {
          event = processed;
          message = event.message == null ? '' : String(event.message);
        }
      }
      var row = {
        ts: event.ts || Date.now(),
        app: event.app || config.app,
        instance: event.instance || config.instance,
        level: String(event.level || 'INFO').toUpperCase(),
        logger: event.logger || 'browser',
        thread: 'main',
        message: message
      };
      if (event.stacktrace) {
        row.stacktrace = String(event.stacktrace);
      }
      var mdc = {};
      if (config.sessionId) {
        mdc.sessionId = config.sessionId;
      }
      var page = currentPage();
      if (page) {
        mdc.page = page;
      }
      if (event.mdc) {
        for (var key in event.mdc) {
          if (Object.prototype.hasOwnProperty.call(event.mdc, key)) {
            mdc[key] = event.mdc[key];
          }
        }
      }
      if (Object.keys(mdc).length > 0) {
        row.mdc = mdc;
      }
      queue.push(row);
      if (queue.length >= config.maxBatch) {
        flush();
      }
    } catch (e) {
      /* 采集失败不影响宿主页面 */
    }
  }

  function log(level) {
    var args = Array.prototype.slice.call(arguments, 1);
    push({ level: level, message: format(args), logger: 'browser' });
  }

  function markBlocked(status) {
    if (Number(status) === 429) {
      localBlockedUntil = Date.now() + 30 * 60 * 1000;
      queue.length = 0;
    }
  }

  function send(body) {
    if (localBlockedUntil > Date.now()) {
      return Promise.resolve();
    }
    var payload;
    try { payload = JSON.parse(body); } catch (e) { return Promise.resolve(); }
    var linked = createLinkedAbortController(null);
    var sending = postJson(config.endpoint, payload, global.fetch, linked && linked.signal);
    return bounded(sending, SEND_TIMEOUT_MS, linked, null)
      .catch(function () { /* 日志通道不得影响业务 */ });
  }

  function flush() {
    if (flushing || queue.length === 0) {
      return;
    }
    var batch = queue.splice(0, queue.length);
    try {
      flushing = true;
       Promise.resolve(send(JSON.stringify({ events: batch })))
        .catch(function () { /* 忽略 */ })
        .then(function () {
          flushing = false;
           if (queue.length >= config.maxBatch) flush();
        });
    } catch (e) {
      /* 忽略 */
      flushing = false;
    }
  }

  function schedule() {
    if (timer || config.flushInterval <= 0) {
      return;
    }
    timer = setInterval(function () {
       flush();
    }, config.flushInterval);
  }

  function installConsole() {
    if (!global.console) {
      return;
    }
    var floor = minWeight();
    ['error', 'warn', 'info', 'log', 'debug'].forEach(function (method) {
      originalConsole[method] = global.console[method];
      global.console[method] = function () {
        var args = Array.prototype.slice.call(arguments);
        try {
          var level = CONSOLE_LEVEL[method];
          if (LEVEL_WEIGHT[level] >= floor) {
            push({ level: level, message: format(args), logger: 'console' });
          }
        } catch (e) {
          /* 采集失败不影响原 console */
        }
        try {
          originalConsole[method].apply(global.console, args);
        } catch (e) {
          /* 忽略 */
        }
      };
    });
  }

  function installErrors() {
    // capture=true：资源加载错误（img/script/link）不冒泡，只能在捕获阶段在 window 上收到
    global.addEventListener('error', function (event) {
      try {
        var target = event && event.target;
        if (config.resources && target && target !== global && (target.src || target.href)) {
          push({
            level: 'ERROR',
            logger: 'resource',
            message: '资源加载失败: ' + (target.tagName || 'resource') + ' ' + (target.src || target.href)
          });
          return;
        }
        if (!config.errors) {
          return;
        }
        var message = event && event.message ? event.message : 'script error';
        push({
          level: 'ERROR',
          logger: 'window.onerror',
          message: message,
          stacktrace: event && event.error && event.error.stack ? event.error.stack : ''
        });
      } catch (e) {
        /* 忽略 */
      }
    }, true);
    global.addEventListener('unhandledrejection', function (event) {
      try {
        var reason = event && event.reason ? event.reason : 'unhandled rejection';
        push({
          level: 'ERROR',
          logger: 'unhandledrejection',
          message: reason instanceof Error ? reason.message : String(reason),
          stacktrace: reason instanceof Error && reason.stack ? reason.stack : ''
        });
      } catch (e) {
        /* 忽略 */
      }
    });
  }

  function isCodecRequest(headers) {
    var names = ['x-codec-trace-id', 'x-codec-chunk-index', 'x-codec-chunk-total'];
    for (var i = 0; i < names.length; i++) {
      try {
        if (headers && typeof headers.get === 'function' && headers.get(names[i])) return true;
        if (Array.isArray(headers) && headers.some(function (pair) {
          return pair && String(pair[0]).toLowerCase() === names[i];
        })) return true;
        if (headers) {
          for (var key in headers) {
            if (Object.prototype.hasOwnProperty.call(headers, key)
                && String(key).toLowerCase() === names[i] && headers[key] != null) return true;
          }
        }
      } catch (e) { /* 忽略 */ }
    }
    return false;
  }

  function isLoggerRequest(url, headers) {
    var value = String(url || '');
    return value.indexOf('/v2/logger/') !== -1 || value.indexOf(config.endpoint) !== -1 || isCodecRequest(headers);
  }

  /** 不给跨源业务请求添加自定义 trace 头，避免新增 CORS 预检并改变原请求结果。 */
  function isSameOriginRequest(url) {
    try {
      var location = global.location;
      if (!location || !location.href || !location.origin) return false;
      return new URL(String(url), location.href).origin === location.origin;
    } catch (e) {
      return false;
    }
  }

  function endpointFor(suffix) {
    return String(config.endpoint).replace(/\/ingest\/?$/, suffix);
  }

  function safePath(url) {
    try { return new URL(String(url), global.location && global.location.href || 'http://localhost').pathname; }
    catch (e) { return String(url || '').split('?')[0].slice(0, 512); }
  }

  var TRACE_BODY_LIMIT = 2048;
  var TRACE_BODY_TIMEOUT_MS = 1200;

  /** 仅保留可读文本并限制长度；文件、Blob、二进制请求体不进入 trace。 */
  function traceBody(value) {
    if (typeof value !== 'string') {
      try {
        if (typeof global.URLSearchParams === 'function' && value instanceof global.URLSearchParams) {
          value = value.toString();
        } else {
          return '';
        }
      } catch (e) { return ''; }
    }
    return value.length > TRACE_BODY_LIMIT ? value.slice(0, TRACE_BODY_LIMIT) + '...(截断)' : value;
  }

  function isTextContentType(contentType) {
    return /(?:^text\/|json|xml|javascript|x-www-form-urlencoded)/i.test(String(contentType || ''));
  }

  /** 有界读取文本流；失败、超时或取消只丢弃采集数据。 */
  function readLimitedTextBody(stream, signal) {
    try {
      if (!stream || typeof stream.getReader !== 'function') return Promise.resolve('');
      var reader = stream.getReader();
      var chunks = [];
      var total = 0;
      var settled = false;
      var timerId;
      var onAbort;
      var decode = function () {
        var bytes = new Uint8Array(total);
        var offset = 0;
        for (var i = 0; i < chunks.length; i++) {
          bytes.set(chunks[i], offset);
          offset += chunks[i].length;
        }
        try {
          return typeof global.TextDecoder === 'function'
            ? new global.TextDecoder('utf-8').decode(bytes)
            : String.fromCharCode.apply(null, Array.prototype.slice.call(bytes));
        } catch (e) { return ''; }
      };
      return new Promise(function (resolve) {
        var cancelReader = function () {
          try { Promise.resolve(reader.cancel()).catch(function () { /* 忽略 */ }); } catch (e) { /* 忽略 */ }
        };
        var finish = function (value, cancel) {
          if (settled) return;
          settled = true;
          if (typeof global.clearTimeout === 'function') global.clearTimeout(timerId);
          if (signal && onAbort && typeof signal.removeEventListener === 'function') {
            signal.removeEventListener('abort', onAbort);
          }
          if (cancel) cancelReader();
          resolve(value || '');
        };
        onAbort = function () { finish('', true); };
        timerId = global.setTimeout(function () { finish('', true); }, TRACE_BODY_TIMEOUT_MS);
        if (signal && typeof signal.addEventListener === 'function') {
          signal.addEventListener('abort', onAbort, { once: true });
          if (signal.aborted) {
            onAbort();
            return;
          }
        }
        var read = function () {
          if (settled) return;
          try {
            reader.read().then(function (result) {
              if (settled) return;
              if (result.done) {
                finish(decode(), false);
                return;
              }
              var chunk = result.value instanceof Uint8Array ? result.value : new Uint8Array(result.value);
              var remaining = TRACE_BODY_LIMIT - total;
              var accepted = chunk.subarray(0, Math.max(0, remaining));
              if (accepted.length) {
                chunks.push(accepted);
                total += accepted.length;
              }
              if (chunk.length > accepted.length || total >= TRACE_BODY_LIMIT) {
                finish(decode() + '...(截断)', true);
                return;
              }
              read();
            }, function () { finish('', false); });
          } catch (e) {
            finish('', false);
          }
        };
        read();
      });
    } catch (e) {
      return Promise.resolve('');
    }
  }

  /** 只读 Request.clone() 的有限文本字节，不消费原请求体。 */
  function captureFetchRequestBody(input, init, signal) {
    try {
      if (init && Object.prototype.hasOwnProperty.call(init, 'body') && init.body !== undefined) {
        return Promise.resolve(traceBody(init.body));
      }
      if (!input || typeof input.clone !== 'function') return Promise.resolve('');
      var contentType = input.headers && typeof input.headers.get === 'function'
        ? input.headers.get('content-type') : '';
      if (contentType && !isTextContentType(contentType)) return Promise.resolve('');
      var clone = input.clone();
      return readLimitedTextBody(clone.body, signal).catch(function () { return ''; });
    } catch (e) {
      return Promise.resolve('');
    }
  }

  /** 只读 Response.clone() 的有限字节，不消费原响应流，也不等待它影响业务调用方。 */
  function captureFetchResponseBody(response, signal) {
    try {
      if (!response || !response.headers || !isTextContentType(response.headers.get('content-type'))) {
        return Promise.resolve('');
      }
      var clone = response.clone();
      return readLimitedTextBody(clone.body, signal).catch(function () { return ''; });
    } catch (e) {
      return Promise.resolve('');
    }
  }

  function captureXhrResponseBody(xhr) {
    try {
      if (xhr.responseType === '' || xhr.responseType === 'text') return traceBody(xhr.responseText);
      if (xhr.responseType === 'json' && xhr.response != null) return traceBody(JSON.stringify(xhr.response));
    } catch (e) { /* 忽略不可读响应 */ }
    return '';
  }

  function postJson(url, body, rawFetch, signal) {
    if (localBlockedUntil > Date.now()) return Promise.reject(new Error('logger locally paused'));
    if (signal && signal.aborted) return Promise.reject(abortError());
    var headers = { 'Content-Type': 'application/json', 'x-logger-app': config.app };
    if (config.token) headers['x-logger-token'] = config.token;
    if (config.headers) {
      for (var key in config.headers) {
        if (Object.prototype.hasOwnProperty.call(config.headers, key)) headers[key] = config.headers[key];
      }
    }
    var transport = global.__LOGGER_SDK_TRANSPORT__;
    var sending;
    try {
    if (typeof transport === 'function') {
        sending = transport({
          url: url,
           method: 'POST',
           headers: headers,
           body: body,
           signal: signal,
           hc: { codec: true, noToast: true, showLoading: false, retry: false }
        });
    } else {
      sending = rawFetch.call(global, url, {
        method: 'POST', headers: headers,
        body: typeof body === 'string' ? body : JSON.stringify(body),
        credentials: 'same-origin', signal: signal
      }).then(function (response) {
      return response.text().then(function (text) {
        var data = null;
        try { data = text ? JSON.parse(text) : null; } catch (e) { data = text; }
        return { status: response.status, data: data, headers: response.headers };
      });
      });
    }
    } catch (error) { sending = Promise.reject(error); }
    return Promise.resolve(sending).then(function (response) {
      markBlocked(response && response.status);
      markBlocked(response && response.data && response.data.code);
      return response;
    }, function (error) {
      markBlocked(error && (error.status || (error.response && error.response.status)));
      var data = error && (error.data || (error.response && error.response.data));
      markBlocked(data && data.code);
      throw error;
    });
  }

  function protocolPost(url, body, rawFetch, signal) {
    return postJson(url, body, rawFetch, signal).then(function (response) {
      if (!response || response.status < 200 || response.status >= 300) {
        markBlocked(response && response.status);
        var failure = new Error('logger protocol http ' + (response && response.status));
        failure.status = response && response.status;
        failure.data = response && response.data;
        throw failure;
      }
      var envelope = response.data;
      if (envelope && typeof envelope === 'object'
          && (envelope.success === false || (envelope.code !== undefined && envelope.code !== 0 && envelope.code !== '0'
          && envelope.code !== '00000' && envelope.success !== true))) {
        var rejected = new Error(envelope.message || 'logger protocol rejected');
        rejected.status = response.status;
        rejected.data = envelope;
        throw rejected;
      }
      return envelope && typeof envelope === 'object' && Object.prototype.hasOwnProperty.call(envelope, 'data')
        ? envelope.data : envelope;
    });
  }

  function createLinkedAbortController(parentSignal) {
    if (typeof global.AbortController !== 'function') return null;
    var controller = new global.AbortController();
    var onAbort = null;
    if (parentSignal && typeof parentSignal.addEventListener === 'function') {
      onAbort = function () { controller.abort(); };
      if (parentSignal.aborted) {
        controller.abort();
      } else {
        parentSignal.addEventListener('abort', onAbort, { once: true });
      }
    }
    return { controller: controller, signal: controller.signal, parent: parentSignal, onAbort: onAbort };
  }

  function disposeLinkedAbortController(linked) {
    if (!linked || !linked.parent || !linked.onAbort
        || typeof linked.parent.removeEventListener !== 'function') return;
    linked.parent.removeEventListener('abort', linked.onAbort);
  }

  function abortError() {
    var error = new Error('logger request aborted');
    error.name = 'AbortError';
    return error;
  }

  /** XHR.send 已经向调用方返回后才可能完成 trace；此时不能同步抛回原始异常，
   * 但也不能静默吞掉业务 send 的失败。用下一个任务抛出，保持 window.onerror 可见。 */
  function surfaceDelayedSendError(error) {
    if (typeof global.setTimeout === 'function') {
      global.setTimeout(function () { throw error; }, 0);
    } else if (global.console && typeof global.console.error === 'function') {
      try { global.console.error(error); } catch (ignored) { /* 忽略 */ }
    }
  }

  function bounded(promise, timeoutMs, linked, parentSignal) {
    return new Promise(function (resolve, reject) {
      var settled = false;
      var finish = function (error, value) {
        if (settled) return;
        settled = true;
        clearTimeout(timerId);
        if (parentSignal && typeof parentSignal.removeEventListener === 'function') {
          parentSignal.removeEventListener('abort', onAbort);
        }
        if (error) reject(error); else resolve(value);
      };
      var onAbort = function () { finish(abortError()); };
      var timerId = setTimeout(function () {
        if (!settled) {
          finish(new Error('logger protocol timeout'));
          if (linked && linked.controller) {
            try { linked.controller.abort(); } catch (e) { /* 忽略 */ }
          }
        }
      }, timeoutMs);
      if (parentSignal && typeof parentSignal.addEventListener === 'function') {
        parentSignal.addEventListener('abort', onAbort, { once: true });
        if (parentSignal.aborted) onAbort();
      }
      Promise.resolve(promise).then(function (value) {
        finish(null, value);
      }, function (error) {
        finish(error);
      });
    });
  }

  /** 协议调用超时必须同时中止底层 fetch，不能只让包装 Promise 超时。 */
  function protocolCall(url, body, rawFetch, parentSignal) {
    var linked = createLinkedAbortController(parentSignal);
    var signal = linked ? linked.signal : parentSignal;
    var promise = protocolPost(url, body, rawFetch, signal);
    return bounded(promise, 1200, linked, parentSignal).then(function (value) {
      disposeLinkedAbortController(linked);
      return value;
    }, function (error) {
      disposeLinkedAbortController(linked);
      throw error;
    });
  }

  function beginRequestTrace(method, url, requestBody, rawFetch, state, signal) {
    if (!config.trace || state.cancelled || (signal && signal.aborted) || localBlockedUntil > Date.now()) {
      return Promise.resolve(null);
    }
    return protocolCall(endpointFor('/trace/register'), {}, rawFetch, signal)
      .then(function (registered) {
        if (!registered || !registered.traceId || state.cancelled || (signal && signal.aborted)
            || localBlockedUntil > Date.now()) return null;
        var traceId = String(registered.traceId);
        return Promise.resolve(requestBody).then(function (body) {
          if (state.cancelled || (signal && signal.aborted) || localBlockedUntil > Date.now()) return null;
          return protocolCall(endpointFor('/trace/report'), {
            traceId: traceId,
            phase: 'request',
            method: method,
            path: safePath(url),
            durationMs: 0,
            requestBody: body,
            responseBody: ''
          }, rawFetch, signal).then(function () {
            return state.cancelled || (signal && signal.aborted) || localBlockedUntil > Date.now() ? null : traceId;
          });
        });
      }).catch(function (error) {
        var status = Number(error && (error.status || (error.response && error.response.status)));
        markBlocked(status);
        return null;
      });
  }

  function reportResponse(traceId, method, url, status, durationMs, requestBody, responseBody, rawFetch, state, signal) {
    if (!traceId || (state && state.cancelled) || (signal && signal.aborted) || localBlockedUntil > Date.now()) return;
    try {
      Promise.resolve(protocolCall(endpointFor('/trace/report'), {
        traceId: traceId,
        phase: 'response',
        method: method,
        path: safePath(url),
        status: status,
        durationMs: Math.max(0, durationMs),
        requestBody: requestBody,
        responseBody: responseBody
      }, rawFetch, signal)).catch(function (error) {
        markBlocked(error && (error.status || (error.response && error.response.status)));
        /* 追踪失败不影响业务 */
      });
    } catch (error) {
      markBlocked(error && (error.status || (error.response && error.response.status)));
    }
  }

  /** fetch / XHR 统一包装：请求各自持有 traceId，Logger 协议与 codec 分块不递归。 */
  function installHttp() {
    if (typeof global.fetch === 'function') {
      var originalFetch = global.fetch;
      global.fetch = function () {
        var self = this;
        var args = Array.prototype.slice.call(arguments);
        var input = args[0];
        var init = args[1] || {};
        var url = typeof input === 'string' ? input : (input && input.url) || '';
        var method = String(init.method || (input && input.method) || 'GET').toUpperCase();
        var headers;
        try {
          headers = new Headers(init.headers !== undefined ? init.headers : (input && input.headers || {}));
        } catch (e) { headers = {}; }
        var excluded = isLoggerRequest(url, headers);
        var sameOrigin = isSameOriginRequest(url);
        // null 明确解除 Request.signal；只有 undefined 才继承原 Request 的信号。
        var signal = init.signal !== undefined ? init.signal : (input && input.signal) || null;
          if (excluded || !config.trace || !sameOrigin) {
           var direct = originalFetch.apply(self, args);
          if (!excluded && config.network && url) observeFetch(direct, method, url);
          return direct;
        }

          if (signal && signal.aborted) return originalFetch.apply(self, args);
          var state = { cancelled: false };
          var requestBody = '';
          var requestBodyPromise = captureFetchRequestBody(input, init, signal).then(function (body) {
            requestBody = body;
            return body;
          }, function () { return ''; });
          var tracePromise = Promise.resolve().then(function () {
             return beginRequestTrace(method, url, requestBodyPromise, originalFetch, state, signal);
          }).catch(function () {
            return null;
          });
         var callBusiness = function (traceId) {
           if (signal && signal.aborted) state.cancelled = true;
           if (state.cancelled) return originalFetch.apply(self, args);
           var callArgs = args.slice();
          if (traceId && !state.cancelled) {
            try {
              var callInit = Object.assign({}, callArgs[1] || {});
               var outgoing = new Headers(callInit.headers !== undefined
                 ? callInit.headers : (input && input.headers || {}));
              outgoing.set('x-trace-id', traceId);
              callInit.headers = outgoing;
              callArgs[1] = callInit;
            } catch (e) { /* 原请求仍照常执行 */ }
          }
           var startedAt = Date.now();
           var business = originalFetch.apply(self, callArgs);
           try {
           var onBusinessAbort = function () { state.cancelled = true; };
           if (signal && typeof signal.addEventListener === 'function') {
             signal.addEventListener('abort', onBusinessAbort, { once: true });
           }
           var finishBusiness = function () {
             if (signal && typeof signal.removeEventListener === 'function') {
               signal.removeEventListener('abort', onBusinessAbort);
             }
           };
             Promise.resolve(business).then(function (response) {
              finishBusiness();
              var responseDuration = Date.now() - startedAt;
              captureFetchResponseBody(response, signal).then(function (responseBody) {
                reportResponse(traceId, method, url, response && response.status,
                  responseDuration, requestBody, responseBody, originalFetch, state, signal);
              });
            }, function () {
              finishBusiness();
              reportResponse(traceId, method, url, 0, Date.now() - startedAt,
                requestBody, '', originalFetch, state, signal);
            }).catch(function () {
              finishBusiness();
              /* 分离的观测链只做尽力而为；不得产生 unhandledrejection。 */
            });
             if (config.network) observeFetch(business, method, url);
           } catch (e) { /* 日志观测失败仍返回原业务 Promise */ }
          return business;
        };

        if (signal && typeof signal.addEventListener === 'function') {
          if (signal.aborted) return originalFetch.apply(self, args);
          return new Promise(function (resolve, reject) {
            var settled = false;
            var onAbort = function () {
              if (settled) return;
              settled = true;
              state.cancelled = true;
              signal.removeEventListener('abort', onAbort);
              Promise.resolve().then(function () {
                try { resolve(originalFetch.apply(self, args)); } catch (error) { reject(error); }
              });
            };
            signal.addEventListener('abort', onAbort, { once: true });
            var startBusiness = function (traceId) {
              if (settled) return;
              settled = true;
              signal.removeEventListener('abort', onAbort);
              try { resolve(callBusiness(traceId)); } catch (error) { reject(error); }
            };
            tracePromise.then(startBusiness, function () { startBusiness(null); }).catch(function () {
              /* 业务失败已由 resolve/reject 交还 fetch 调用方。 */
            });
          });
        }
        return tracePromise.then(callBusiness, function () { return callBusiness(null); });
      };
    }

    if (typeof global.XMLHttpRequest === 'function') {
       var originalOpen = global.XMLHttpRequest.prototype.open;
       var originalSend = global.XMLHttpRequest.prototype.send;
       var originalSetRequestHeader = global.XMLHttpRequest.prototype.setRequestHeader;
       var originalAbort = global.XMLHttpRequest.prototype.abort;
        var removeTraceListener = function (xhr) {
         var listener = xhr.__loggerLoadendHandler;
         if (!listener) return;
         try { xhr.removeEventListener('loadend', listener); } catch (e) { /* 忽略 */ }
          xhr.__loggerLoadendHandler = null;
        };
        var removeNetworkListener = function (xhr) {
          var listener = xhr.__loggerNetworkLoadendHandler;
          if (!listener) return;
          try { xhr.removeEventListener('loadend', listener); } catch (e) { /* 忽略 */ }
          xhr.__loggerNetworkLoadendHandler = null;
        };
          var dispatchTerminalEvents = function (xhr, type, generation) {
            var EventConstructor = typeof global.ProgressEvent === 'function'
              ? global.ProgressEvent : global.Event;
            if (typeof EventConstructor !== 'function') return;
            try { xhr.dispatchEvent(new EventConstructor(type)); } catch (e) { /* 忽略 */ }
            // error/abort 处理器可能立即 open/send；旧 loadend 不得结算新请求。
            if (generation !== xhr.__loggerGeneration) return;
            try { xhr.dispatchEvent(new EventConstructor('loadend')); } catch (e) { /* 忽略 */ }
          };
          var finishDelayedSend = function (xhr, state, controller, error) {
           state.cancelled = true;
           if (controller) {
             try { controller.abort(); } catch (e) { /* 忽略 */ }
           }
           if (xhr.__loggerTraceState !== state) {
             surfaceDelayedSendError(error);
             return;
           }
           var generation = xhr.__loggerGeneration;
          xhr.__loggerStarted = false;
         xhr.__loggerPendingSend = false;
         xhr.__loggerTraceState = null;
          xhr.__loggerTraceController = null;
           removeTraceListener(xhr);
           removeNetworkListener(xhr);
           dispatchTerminalEvents(xhr, 'error', generation);
           surfaceDelayedSendError(error);
        };
        global.XMLHttpRequest.prototype.open = function (method, url, async) {
            removeTraceListener(this);
            removeNetworkListener(this);
           if (this.__loggerTraceController) {
             try { this.__loggerTraceController.abort(); } catch (e) { /* 忽略 */ }
           }
          if (this.__loggerTraceState) this.__loggerTraceState.cancelled = true;
          this.__loggerGeneration = (this.__loggerGeneration || 0) + 1;
         this.__loggerUrl = String(url || '');
         this.__loggerMethod = String(method || 'GET').toUpperCase();
         this.__loggerAsync = async !== false;
         this.__loggerHeaders = {};
         this.__loggerAborted = false;
         this.__loggerStarted = false;
          this.__loggerTraceState = null;
          this.__loggerTraceController = null;
          this.__loggerPendingSend = false;
        return originalOpen.apply(this, arguments);
      };
      global.XMLHttpRequest.prototype.setRequestHeader = function (name, value) {
        try { this.__loggerHeaders[String(name).toLowerCase()] = String(value); } catch (e) { /* 忽略 */ }
        return originalSetRequestHeader.apply(this, arguments);
      };
        global.XMLHttpRequest.prototype.abort = function () {
          var delayedSend = this.__loggerPendingSend;
          this.__loggerAborted = true;
         this.__loggerGeneration = (this.__loggerGeneration || 0) + 1;
         if (this.__loggerTraceState) this.__loggerTraceState.cancelled = true;
          if (this.__loggerTraceController) {
            try { this.__loggerTraceController.abort(); } catch (e) { /* 忽略 */ }
          }
           removeTraceListener(this);
           removeNetworkListener(this);
          this.__loggerPendingSend = false;
          this.__loggerStarted = false;
          this.__loggerTraceState = null;
          this.__loggerTraceController = null;
            var generation = this.__loggerGeneration;
            var result = originalAbort.apply(this, arguments);
           // send() 已返回给调用方，但 trace 尚未完成时，原生 XHR 尚未真正发送；
           // abort() 因此不会触发标准 abort/loadend。补发这两个事件，维持调用方契约。
            if (delayedSend && generation === this.__loggerGeneration) {
              dispatchTerminalEvents(this, 'abort', generation);
           }
           return result;
         };
       global.XMLHttpRequest.prototype.send = function () {
         var xhr = this;
        var url = String(xhr.__loggerUrl || '');
        var method = String(xhr.__loggerMethod || 'GET');
        var headers = xhr.__loggerHeaders || {};
        var excluded = isLoggerRequest(url, headers);
        if (excluded || !config.trace || !isSameOriginRequest(url)) {
          if (config.network && url && !excluded) observeXhr(xhr, method, url);
          return originalSend.apply(xhr, arguments);
        }
          var body = arguments[0];
          var generation = xhr.__loggerGeneration;
          if (xhr.readyState !== 1) return originalSend.apply(xhr, arguments);
          if (xhr.__loggerPendingSend || xhr.__loggerStarted) {
            throw new Error('Failed to execute send: XMLHttpRequest is already sending');
          }
          xhr.__loggerAborted = false;
         if (xhr.__loggerAsync === false) {
           if (config.network) observeXhr(xhr, method, url);
           return originalSend.apply(xhr, arguments);
         }
          var state = { cancelled: false };
          var traceController = typeof global.AbortController === 'function'
            ? new global.AbortController() : null;
           xhr.__loggerTraceState = state;
           xhr.__loggerTraceController = traceController;
           xhr.__loggerPendingSend = true;
         var startedAt = 0;
         var traceId = null;
         var measured = false;
          var loadendHandler = function () {
             if (generation !== xhr.__loggerGeneration) return;
            try {
              if (!measured && xhr.__loggerStarted && traceId && !state.cancelled) {
             measured = true;
               reportResponse(traceId, method, url, xhr.status || 0, Date.now() - startedAt,
                  traceBody(body), captureXhrResponseBody(xhr), global.fetch, state,
                  traceController && traceController.signal);
            }
             } catch (e) { /* 响应采集失败不影响业务 loadend */ }
             finally {
               if (generation !== xhr.__loggerGeneration) return;
               xhr.__loggerLoadendHandler = null;
              xhr.__loggerStarted = false;
              xhr.__loggerPendingSend = false;
              xhr.__loggerTraceState = null;
              xhr.__loggerTraceController = null;
            }
         };
         xhr.__loggerLoadendHandler = loadendHandler;
          try { xhr.addEventListener('loadend', loadendHandler, { once: true }); }
          catch (e) { /* 日志监听失败不阻止 send */ }
         if (config.network) observeXhr(xhr, method, url);
          var startBusiness = function (id) {
            if (generation !== xhr.__loggerGeneration || xhr.__loggerAborted || state.cancelled
                || xhr.__loggerStarted) return;
            traceId = id;
            if (traceId) {
              try { originalSetRequestHeader.call(xhr, 'x-trace-id', traceId); }
              catch (e) { traceId = null; }
            }
            xhr.__loggerStarted = true;
            xhr.__loggerPendingSend = false;
            try {
              startedAt = Date.now();
              originalSend.call(xhr, body);
            } catch (error) {
              finishDelayedSend(xhr, state, traceController, error);
            }
          };
           Promise.resolve().then(function () {
              return beginRequestTrace(method, url, traceBody(body), global.fetch, state,
               traceController && traceController.signal);
            }).then(startBusiness, function () {
              startBusiness(null);
            }).catch(function (error) {
              /* 终结分离的异步链；发生在业务 send 之后的异常不能再次发送。 */
              if (generation !== xhr.__loggerGeneration || state.cancelled) return;
              finishDelayedSend(xhr, state, traceController, error);
            });
      };
    }
  }

  function observeFetch(promise, method, url) {
    try {
      Promise.resolve(promise).then(function (response) {
        if (response && response.status >= 400) {
          push({ level: 'ERROR', logger: 'network.fetch', message: method + ' ' + url + ' -> HTTP ' + response.status });
        }
      }).catch(function () {
        push({ level: 'ERROR', logger: 'network.fetch', message: method + ' ' + url + ' -> 网络失败' });
      });
    } catch (e) { /* 忽略 */ }
  }

  function observeXhr(xhr, method, url) {
    try {
      var previous = xhr.__loggerNetworkLoadendHandler;
      if (previous) xhr.removeEventListener('loadend', previous);
      var generation = xhr.__loggerGeneration;
      var handler = function () {
        if (generation !== xhr.__loggerGeneration) return;
        xhr.__loggerNetworkLoadendHandler = null;
        var status = xhr.status;
        if (status === 0 || status >= 400) {
          push({ level: 'ERROR', logger: 'network.xhr', message: method + ' ' + url + ' -> '
            + (status === 0 ? '网络失败' : 'HTTP ' + status) });
        }
      };
      xhr.__loggerNetworkLoadendHandler = handler;
      xhr.addEventListener('loadend', handler, { once: true });
    } catch (e) { /* 忽略 */ }
  }

  global.LoggerJS = {
    init: function (options) {
      try {
        options = options || {};
        for (var key in options) {
          if (Object.prototype.hasOwnProperty.call(options, key)) {
            config[key] = options[key];
          }
        }
        if (!config.app) {
          config.app = global.location ? global.location.hostname : 'browser';
        }
        ensureSessionId();
        if (config.console && !installed) {
          installConsole();
        }
        if ((config.errors || config.resources) && !installed) {
          installErrors();
        }
        if ((config.trace || config.network) && !installed) {
          installHttp();
        }
        installed = true;
        schedule();
        global.addEventListener('pagehide', function () {
          flush();
        });
        global.addEventListener('visibilitychange', function () {
          if (global.document && global.document.visibilityState === 'hidden') {
             flush();
          }
        });
      } catch (e) {
        /* 初始化失败不影响宿主页面 */
      }
    },
    push: push,
    log: function () { log.apply(null, ['INFO'].concat(Array.prototype.slice.call(arguments))); },
    info: function () { log.apply(null, ['INFO'].concat(Array.prototype.slice.call(arguments))); },
    warn: function () { log.apply(null, ['WARN'].concat(Array.prototype.slice.call(arguments))); },
    error: function () { log.apply(null, ['ERROR'].concat(Array.prototype.slice.call(arguments))); },
    debug: function () { log.apply(null, ['DEBUG'].concat(Array.prototype.slice.call(arguments))); },
    getSessionId: function () { return config.sessionId; },
     flush: function () { flush(); }
  };
})(typeof window !== 'undefined' ? window : this);
