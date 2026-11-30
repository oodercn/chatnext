'use strict';

/**
 * OpenAI 兼容的 mock LLM，供端到端测试使用。
 *
 * 第一轮（无 tool 消息）返回 time.now 工具调用，第二轮返回固定文本，流式输出 SSE。
 */
const http = require('http');

const port = Number(process.env.MOCK_LLM_PORT || 19090);
const TEXT = '现在是 mock 时间。';

function chunk(delta, finishReason) {
    return JSON.stringify({
        id: 'mock-chat',
        object: 'chat.completion.chunk',
        created: Math.floor(Date.now() / 1000),
        model: 'mock',
        choices: [{ index: 0, delta: delta, finish_reason: finishReason || null }]
    });
}

function sendJson(res, status, body) {
    const data = JSON.stringify(body);
    res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8' });
    res.end(data);
}

function handleChat(req, res, body) {
    const messages = Array.isArray(body.messages) ? body.messages : [];
    const hasToolResult = messages.some((item) => item.role === 'tool');
    res.writeHead(200, {
        'Content-Type': 'text/event-stream; charset=utf-8',
        'Cache-Control': 'no-cache',
        Connection: 'keep-alive'
    });

    if (!hasToolResult) {
        const call = {
            tool_calls: [{
                index: 0,
                id: 'call_mock',
                type: 'function',
                function: { name: 'time.now', arguments: '{}' }
            }]
        };
        res.write('data: ' + chunk(call) + '\n\n');
        res.write('data: ' + chunk({}, 'tool_calls') + '\n\n');
        res.write('data: [DONE]\n\n');
        res.end();
        return;
    }

    const parts = ['现在是', ' mock ', '时间。'];
    let index = 0;
    const timer = setInterval(() => {
        if (index < parts.length) {
            res.write('data: ' + chunk({ content: parts[index] }) + '\n\n');
            index++;
            return;
        }
        clearInterval(timer);
        res.write('data: ' + chunk({}, 'stop') + '\n\n');
        res.write('data: [DONE]\n\n');
        res.end();
    }, 350);
    res.on('close', () => clearInterval(timer));
}

const server = http.createServer((req, res) => {
    const url = req.url || '';
    if (req.method === 'GET' && url.startsWith('/v1/models')) {
        sendJson(res, 200, { object: 'list', data: [{ id: 'mock', object: 'model' }] });
        return;
    }
    if (req.method !== 'POST' || !url.startsWith('/v1/chat/completions')) {
        sendJson(res, 404, { error: 'not found' });
        return;
    }
    let raw = '';
    req.on('data', (part) => { raw += part; });
    req.on('end', () => {
        let body = {};
        try {
            body = raw ? JSON.parse(raw) : {};
        } catch (error) {
            sendJson(res, 400, { error: 'invalid json' });
            return;
        }
        handleChat(req, res, body);
    });
});

server.listen(port, '127.0.0.1', () => {
    process.stdout.write('mock llm listening on http://127.0.0.1:' + port + '/v1\n');
});
