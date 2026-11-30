'use strict';

/** 以 target 下的可执行 jar 启动 chatnext，供 Playwright webServer 使用。 */
const { spawn } = require('child_process');
const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..');
const target = path.join(root, 'target');

if (!fs.existsSync(target)) {
    console.error('未找到 target 目录，请先执行: mvn -DskipTests package');
    process.exit(1);
}

const jars = fs.readdirSync(target)
    .filter((name) => /^chatnext-.*\.jar$/.test(name))
    .filter((name) => !name.includes('-sources') && !name.includes('-javadoc'))
    .map((name) => ({ name: name, mtime: fs.statSync(path.join(target, name)).mtimeMs }))
    .sort((a, b) => b.mtime - a.mtime)
    .map((item) => item.name);

if (!jars.length) {
    console.error('未找到 chatnext jar，请先执行: mvn -DskipTests package');
    process.exit(1);
}

const runDir = path.join(target, 'e2e');
fs.mkdirSync(path.join(runDir, 'workspace'), { recursive: true });

const jar = path.join(target, jars[0]);
const port = process.env.CHATNEXT_PORT || '18081';
const java = process.env.JAVA_HOME
    ? path.join(process.env.JAVA_HOME, 'bin', process.platform === 'win32' ? 'java.exe' : 'java')
    : 'java';

const child = spawn(java, ['-jar', jar, '--server.port=' + port], {
    cwd: root,
    stdio: 'inherit',
    env: Object.assign({}, process.env, {
        CHATNEXT_TOKEN: process.env.CHATNEXT_TOKEN || 'dev-token',
        CHATNEXT_DB_PATH: path.join(runDir, 'chatnext.db'),
        CHATNEXT_SETTINGS_PATH: path.join(runDir, 'llm-settings.json'),
        CHATNEXT_WORK_DIR: path.join(runDir, 'workspace'),
        CHATNEXT_LLM_BASE_URL: process.env.CHATNEXT_LLM_BASE_URL || 'http://127.0.0.1:19090/v1',
        CHATNEXT_LLM_MODEL: process.env.CHATNEXT_LLM_MODEL || 'mock'
    })
});

['SIGINT', 'SIGTERM'].forEach((signal) => {
    process.on(signal, () => child.kill(signal));
});

child.on('exit', (code) => process.exit(code == null ? 1 : code));
