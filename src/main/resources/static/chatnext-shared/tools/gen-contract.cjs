/**
 * chatnext-shared/tools/gen-contract.cjs — 由权威契约生成前端常量与后端常量
 *
 * 用法：
 *   node shared/chatnext-shared/tools/gen-contract.cjs
 *   node shared/chatnext-shared/tools/gen-contract.cjs <AssistantEvents.java 路径>
 *
 * 输入：contract/events.contract.json（唯一事实源）
 * 输出：contract/events.js（浏览器）、edu AssistantEvents.java（后端常量）
 *
 * 生成后用 `_scratch/wp20-contract.cjs` 校验三方一致；不要手工改生成文件。
 */
const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..');
const contractPath = path.join(root, 'contract', 'events.contract.json');
const jsPath = path.join(root, 'contract', 'events.js');
const javaPath = process.argv[2]
  ? path.resolve(process.argv[2])
  : path.resolve(root, '../../edu-platform/edu-instance-training/src/main/java/net/ooder/edu/training/AssistantEvents.java');

const contract = JSON.parse(fs.readFileSync(contractPath, 'utf8'));
const events = (contract.channels && contract.channels.chat) || [];
const parts = contract.parts || [];
const version = contract.version || '0.0.0';

function constName(name) {
  return String(name).toUpperCase().replace(/[^A-Z0-9]+/g, '_');
}

const jsLines = [
  '/**',
  ' * chatnext-shared/contract/events.js — 聊天事件契约（自动生成，请勿手改）',
  ' *',
  ' * 来源：contract/events.contract.json（v' + version + '）',
  ' * 生成：node shared/chatnext-shared/tools/gen-contract.cjs',
  ' */',
  '(function (global) {',
  "  'use strict';",
  '',
  '  var NAMES = {'
];
events.forEach(function (name, i) {
  jsLines.push('    ' + constName(name) + ": '" + name + "'" + (i === events.length - 1 ? '' : ','));
});
jsLines.push(
  '  };',
  '',
  '  var KNOWN = Object.keys(NAMES).map(function (k) { return NAMES[k]; });',
  '',
  '  global.ChatNextEvents = {',
  "    version: '" + version + "',",
  '    names: NAMES,',
  '    known: function () { return KNOWN.slice(); },',
  '    isKnown: function (name) { return KNOWN.indexOf(String(name)) >= 0; },',
  '    /** 与 chatnext 别名口径一致（当前仅 flow 通道需要，保留兜底） */',
  "    alias: function (name) { return name === 'flow_completed' ? 'flow_complete' : name; }",
  '  };',
  '})(window);',
  ''
);

const javaLines = [
  'package net.ooder.edu.training;',
  '',
  '/**',
  ' * 聊天事件名常量（自动生成，请勿手改）。',
  ' *',
  ' * <p>来源：shared/chatnext-shared/contract/events.contract.json（v' + version + '）。</p>',
  ' */',
  'public final class AssistantEvents {',
  ''
];
events.forEach(function (name, i) {
  javaLines.push('    public static final String ' + constName(name) + ' = "' + name + '";');
  if (i === events.length - 2) {
    javaLines.push('');
  }
});
javaLines.push('', '    /** 分段类型（parts.type）。 */');
parts.forEach(function (name) {
  javaLines.push('    public static final String PART_' + constName(name) + ' = "' + name + '";');
});
javaLines.push('', '    private AssistantEvents() {', '    }', '}', '');

fs.writeFileSync(jsPath, jsLines.join('\n'), 'utf8');
fs.writeFileSync(javaPath, javaLines.join('\n'), 'utf8');
console.log('[gen-contract] version=' + version + ', events=' + events.length + ', parts=' + parts.length);
console.log('[gen-contract] ' + jsPath);
console.log('[gen-contract] ' + javaPath);
