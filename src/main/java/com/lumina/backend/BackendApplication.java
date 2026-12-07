package com.lumina.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.actuate.autoconfigure.data.redis.RedisHealthContributorAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.data.redis.RedisReactiveHealthContributorAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.mail.MailHealthContributorAutoConfiguration;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
// Redis e SMTP nao sao dependencias vitais de disponibilidade: fora do ar nao podem derrubar
// o /actuator/health (o ALB tiraria o backend de servico por causa do cache ou do e-mail).
@SpringBootApplication(exclude = {
		RedisRepositoriesAutoConfiguration.class,
		RedisHealthContributorAutoConfiguration.class,
		RedisReactiveHealthContributorAutoConfiguration.class,
		MailHealthContributorAutoConfiguration.class
})
public class BackendApplication {
	public static void main(String[] args) {
		SpringApplication.run(BackendApplication.class, args);
	}
}
