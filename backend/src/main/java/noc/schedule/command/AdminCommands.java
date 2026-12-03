package noc.schedule.command;

import java.util.Map;
import java.util.function.BiFunction;
import noc.schedule.ScheduleApplication;
import noc.schedule.account.AdminAccountService;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

/** Comandos de terminal que rodam e terminam, sem abrir a API. */
public final class AdminCommands {

	private static final Map<String, BiFunction<AdminAccountService, String, String>> COMMANDS = Map.of("admin-create",
			AdminAccountService::create, "admin-password", AdminAccountService::resetPassword);

	private AdminCommands() {
	}

	public static boolean supports(String command) {
		return COMMANDS.containsKey(command);
	}

	/** Devolve o código de saída do processo. */
	public static int run(String... args) {
		if (args.length != 2 || args[1].isBlank()) {
			System.err.println("Uso: " + args[0] + " <usuário>");
			return 2;
		}
		try (var context = new SpringApplicationBuilder(ScheduleApplication.class).web(WebApplicationType.NONE)
			.bannerMode(Banner.Mode.OFF)
			.properties("logging.level.root=warn")
			.run()) {
			String password = COMMANDS.get(args[0]).apply(context.getBean(AdminAccountService.class), args[1]);
			System.out.println("Senha provisória: " + password);
			System.out.println("Ela não será mostrada de novo e precisa ser trocada no primeiro acesso.");
			return 0;
		}
		catch (IllegalArgumentException ex) {
			System.err.println(ex.getMessage());
			return 1;
		}
	}

}
