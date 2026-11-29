package net.ooder.chatnext;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ChatNextApplication {

    public static void main(String[] args) {
        SpringApplication.run(ChatNextApplication.class, args);
    }
}
