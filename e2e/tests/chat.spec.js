'use strict';

const { test, expect } = require('@playwright/test');

const TOKEN = 'dev-token';
const auth = { 'X-ChatNext-Token': TOKEN };

test.beforeEach(async ({ page }) => {
    await page.goto('/lite.html?token=' + TOKEN);
    await expect(page.locator('#tokenModal')).toBeHidden();
});

test('新建会话、发消息并展示工具调用', async ({ page }) => {
    await page.click('#newChatBtn');
    await page.fill('#input', '现在几点了？请调用工具获取当前时间。');
    await page.click('#sendBtn');

    await expect(page.locator('#taskList')).toContainText('time.now', { timeout: 45000 });
    await expect(page.locator('#messages')).toContainText('mock', { timeout: 45000 });
    await expect(page.locator('#streamStatus')).toHaveText(/完成|空闲/, { timeout: 45000 });

    const response = await page.request.get('/api/chat/conversations', { headers: auth });
    expect(response.ok()).toBeTruthy();
    const data = await response.json();
    const conversations = Array.isArray(data) ? data : (data.conversations || []);
    expect(conversations.length).toBeGreaterThan(0);
});

test('生成过程中可以停止', async ({ page }) => {
    await page.click('#newChatBtn');
    await page.fill('#input', '请慢慢回答');
    await page.click('#sendBtn');

    await expect(page.locator('#sendBtn')).toHaveText('停止', { timeout: 20000 });
    await page.click('#sendBtn');
    await expect(page.locator('#streamStatus')).toHaveText(/已停止|空闲/, { timeout: 30000 });
});

test('切换会话模型写入绑定', async ({ page }) => {
    await page.click('#newChatBtn');
    const select = page.locator('#modelSelect');
    const options = select.locator('option');
    expect(await options.count()).toBeGreaterThan(0);

    const value = await options.first().getAttribute('value');
    await select.selectOption(value);
    await expect(select).toHaveValue(value);
    await expect(page.locator('#streamStatus')).not.toHaveText('生成中');
});

test('上传附件并可查询', async ({ page }) => {
    const created = await page.request.post('/api/chat/conversations', {
        headers: auth,
        data: { title: 'E2E 附件' }
    });
    expect(created.ok()).toBeTruthy();
    const conversationId = (await created.json()).id;

    const upload = await page.request.post('/api/chat/attachments', {
        headers: auth,
        multipart: {
            conversationId: conversationId,
            file: {
                name: 'secret.md',
                mimeType: 'text/markdown',
                buffer: Buffer.from('暗号：蓝鲸 42', 'utf8')
            }
        }
    });
    expect(upload.ok()).toBeTruthy();
    const info = await upload.json();
    expect(info.id).toBeTruthy();
    expect(String(info.rawText || '')).toContain('蓝鲸');

    const list = await page.request.get('/api/chat/attachments?conversationId=' + conversationId, {
        headers: auth
    });
    expect(list.ok()).toBeTruthy();
    const payload = await list.json();
    expect((payload.attachments || []).length).toBeGreaterThan(0);
});

test('刷新后恢复会话与历史消息', async ({ page }) => {
    await page.click('#newChatBtn');
    await page.fill('#input', '历史恢复测试');
    await page.click('#sendBtn');
    await expect(page.locator('#messages')).toContainText('mock', { timeout: 45000 });

    await expect(page.locator('#streamStatus')).toHaveText(/完成|空闲/, { timeout: 45000 });
    await page.reload();
    await expect(page.locator('.conversation-item').first()).toBeVisible({ timeout: 20000 });
    await page.locator('.conversation-item').first().click();
    await expect(page.locator('#messages')).toContainText('历史恢复测试');
});

test('模型管理页可新增供应商', async ({ page }) => {
    await page.goto('/models.html?token=' + TOKEN);
    await expect(page.locator('#tokenBar')).toBeHidden();
    await page.fill('#providerName', 'E2E 供应商');
    await page.fill('#providerBaseUrl', 'http://127.0.0.1:11434/v1');
    await page.click('#providerSubmit');
    await expect(page.locator('#providerRows')).toContainText('E2E 供应商');
});
