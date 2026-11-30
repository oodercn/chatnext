'use strict';

const { defineConfig } = require('@playwright/test');

const baseURL = process.env.CHATNEXT_BASE_URL || 'http://127.0.0.1:18081';
const mockUrl = process.env.MOCK_LLM_URL || 'http://127.0.0.1:19090';
const channel = process.env.PLAYWRIGHT_CHANNEL === undefined
    ? 'chrome'
    : (process.env.PLAYWRIGHT_CHANNEL || undefined);

module.exports = defineConfig({
    testDir: './tests',
    timeout: 90000,
    expect: { timeout: 20000 },
    fullyParallel: false,
    workers: 1,
    retries: process.env.CI ? 1 : 0,
    reporter: [
        ['list'],
        ['html', { outputFolder: 'report', open: 'never' }]
    ],
    use: {
        baseURL: baseURL,
        channel: channel,
        headless: true,
        screenshot: 'only-on-failure',
        trace: 'retain-on-failure'
    },
    webServer: [
        {
            command: 'node mock-llm.js',
            url: mockUrl + '/v1/models',
            reuseExistingServer: !process.env.CI,
            timeout: 30000
        },
        {
            command: 'node start-app.js',
            url: baseURL + '/api/chat/health',
            reuseExistingServer: !process.env.CI,
            timeout: 120000,
            env: Object.assign({}, process.env, {
                CHATNEXT_TOKEN: 'dev-token',
                CHATNEXT_LLM_BASE_URL: mockUrl + '/v1',
                CHATNEXT_LLM_MODEL: 'mock'
            })
        }
    ]
});
