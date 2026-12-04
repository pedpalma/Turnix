package noc.schedule.holiday;

import java.time.LocalDate;
import java.time.Month;
import java.util.Map;
import java.util.TreeMap;

/** Feriados nacionais definidos em lei, iguais todo ano, menos a Sexta-feira Santa. */
final class NationalHolidays {

	private NationalHolidays() {
	}

	static Map<LocalDate, String> of(int year) {
		Map<LocalDate, String> holidays = new TreeMap<>();
		holidays.put(LocalDate.of(year, Month.JANUARY, 1), "Ano Novo");
		holidays.put(easter(year).minusDays(2), "Sexta-feira Santa");
		holidays.put(LocalDate.of(year, Month.APRIL, 21), "Tiradentes");
		holidays.put(LocalDate.of(year, Month.MAY, 1), "Dia do Trabalho");
		holidays.put(LocalDate.of(year, Month.SEPTEMBER, 7), "Independência");
		holidays.put(LocalDate.of(year, Month.OCTOBER, 12), "Nossa Senhora Aparecida");
		holidays.put(LocalDate.of(year, Month.NOVEMBER, 2), "Finados");
		holidays.put(LocalDate.of(year, Month.NOVEMBER, 15), "Proclamação da República");
		holidays.put(LocalDate.of(year, Month.NOVEMBER, 20), "Consciência Negra");
		holidays.put(LocalDate.of(year, Month.DECEMBER, 25), "Natal");
		return holidays;
	}

	/** Domingo de Páscoa pelo algoritmo gregoriano anônimo (Meeus, Jones e Butcher). */
	private static LocalDate easter(int year) {
		int a = year % 19;
		int b = year / 100;
		int c = year % 100;
		int d = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30;
		int e = (32 + 2 * (b % 4) + 2 * (c / 4) - d - c % 4) % 7;
		int f = d + e - 7 * ((a + 11 * d + 22 * e) / 451) + 114;
		return LocalDate.of(year, f / 31, f % 31 + 1);
	}

}
