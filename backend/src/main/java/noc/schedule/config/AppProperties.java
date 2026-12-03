package noc.schedule.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param origin endereço público do site, sem barra no fim. Só ele pode fazer escritas.
 * @param secureCookie se o cookie da sessão exige HTTPS
 */
@ConfigurationProperties("app")
public record AppProperties(String origin, boolean secureCookie) {
}
