package net.ooder.chatnext.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/** 工具安全配置。 */
@ConfigurationProperties(prefix = "chatnext.tools")
public class ToolProperties {

    private FileTool file = new FileTool();
    private HttpTool http = new HttpTool();
    private ShellTool shell = new ShellTool();

    public FileTool getFile() {
        return file;
    }

    public void setFile(FileTool file) {
        this.file = file;
    }

    public HttpTool getHttp() {
        return http;
    }

    public void setHttp(HttpTool http) {
        this.http = http;
    }

    public ShellTool getShell() {
        return shell;
    }

    public void setShell(ShellTool shell) {
        this.shell = shell;
    }

    public static class FileTool {
        /** 单文件写入/读取上限。 */
        private int maxBytes = 1024 * 1024;

        public int getMaxBytes() {
            return maxBytes;
        }

        public void setMaxBytes(int maxBytes) {
            this.maxBytes = maxBytes;
        }
    }

    public static class HttpTool {
        /** http.post 允许访问的域名；为空表示全部拒绝。支持精确域名或 `example.com` 后缀匹配。 */
        private List<String> allowedHosts = new ArrayList<>();

        public List<String> getAllowedHosts() {
            return allowedHosts;
        }

        public void setAllowedHosts(List<String> allowedHosts) {
            this.allowedHosts = allowedHosts;
        }
    }

    public static class ShellTool {
        /** 默认关闭；开启后仍需配置 allowed-commands。 */
        private boolean enabled = false;
        private List<String> allowedCommands = new ArrayList<>();

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public List<String> getAllowedCommands() {
            return allowedCommands;
        }

        public void setAllowedCommands(List<String> allowedCommands) {
            this.allowedCommands = allowedCommands;
        }
    }
}
