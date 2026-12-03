package noc.schedule;

import noc.schedule.command.AdminCommands;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

// As contas ficam no banco; sem isto, o Spring cria um usuário padrão e mostra a senha no log.
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class ScheduleApplication {

	public static void main(String[] args) {
		if (args.length > 0 && AdminCommands.supports(args[0])) {
			System.exit(AdminCommands.run(args));
		}
		SpringApplication.run(ScheduleApplication.class, args);
	}

}
