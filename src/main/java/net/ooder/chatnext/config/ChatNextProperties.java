package net.ooder.chatnext.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "chatnext")
public class ChatNextProperties {

    /** Fixed local token required for every /api/** request. */
    private String token = "dev-token";

    /** SQLite database file. */
    private String dbPath = "./data/chatnext.db";

    /** LLM settings JSON file. */
    private String settingsPath = "./data/llm-settings.json";

    /** Sandbox root for file.read. */
    private String workDir = "./workspace";

    /** How many history messages are sent to the model. */
    private int maxHistory = 20;

    /** Maximum tool-call rounds per user turn. */
    private int maxToolRounds = 3;

    /** SSE timeout in milliseconds. */
    private long sseTimeoutMs = 300_000L;

    /** 单轮上下文 token 预算（含系统提示词与输出预留）。 */
    private int tokenBudget = 8_000;

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getDbPath() {
        return dbPath;
    }

    public void setDbPath(String dbPath) {
        this.dbPath = dbPath;
    }

    public String getSettingsPath() {
        return settingsPath;
    }

    public void setSettingsPath(String settingsPath) {
        this.settingsPath = settingsPath;
    }

    public String getWorkDir() {
        return workDir;
    }

    public void setWorkDir(String workDir) {
        this.workDir = workDir;
    }

    public int getMaxHistory() {
        return maxHistory;
    }

    public void setMaxHistory(int maxHistory) {
        this.maxHistory = maxHistory;
    }

    public int getMaxToolRounds() {
        return maxToolRounds;
    }

    public void setMaxToolRounds(int maxToolRounds) {
        this.maxToolRounds = maxToolRounds;
    }

    public long getSseTimeoutMs() {
        return sseTimeoutMs;
    }

    public void setSseTimeoutMs(long sseTimeoutMs) {
        this.sseTimeoutMs = sseTimeoutMs;
    }

    public int getTokenBudget() {
        return tokenBudget;
    }

    public void setTokenBudget(int tokenBudget) {
        this.tokenBudget = tokenBudget;
    }
}
