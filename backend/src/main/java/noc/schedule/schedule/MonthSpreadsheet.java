package noc.schedule.schedule;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import noc.schedule.schedule.MonthReader.Assignment;
import noc.schedule.schedule.MonthReader.Day;
import noc.schedule.schedule.MonthReader.Person;
import noc.schedule.schedule.MonthService.MonthDetailsResponse;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Planilha de um mês: a grade de todos os dias, o plantão e a tabela só com fins de semana e feriados. As duas grades
 * saem dos mesmos dados.
 */
final class MonthSpreadsheet {

	static final String CONTENT_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

	private static final DateTimeFormatter TITLE = DateTimeFormatter.ofPattern("MMMM 'de' yyyy",
			Locale.forLanguageTag("pt-BR"));

	private static final DateTimeFormatter SHEET_NAME = DateTimeFormatter.ofPattern("LLLL yyyy",
			Locale.forLanguageTag("pt-BR"));

	private static final Map<DayOfWeek, String> WEEKDAYS = new EnumMap<>(Map.of(DayOfWeek.MONDAY, "Seg",
			DayOfWeek.TUESDAY, "Ter", DayOfWeek.WEDNESDAY, "Qua", DayOfWeek.THURSDAY, "Qui", DayOfWeek.FRIDAY, "Sex",
			DayOfWeek.SATURDAY, "Sáb", DayOfWeek.SUNDAY, "Dom"));

	private static final Map<AssignmentStatus, String> STATUS_TEXT = new EnumMap<>(
			Map.of(AssignmentStatus.WORK, "Trabalha", AssignmentStatus.OFF, "Folga", AssignmentStatus.VACATION,
					"Férias", AssignmentStatus.ABSENCE, "Ausência"));

	private static final String HOLIDAY = "Feriado";

	private static final String ON_CALL = "Plantão";

	/** Largura, em caracteres, das colunas dos dias. */
	private static final int DAY_WIDTH = 9;

	private static final int MIN_NAME_WIDTH = 14;

	private static final int MAX_NAME_WIDTH = 40;

	private final XSSFWorkbook workbook = new XSSFWorkbook();

	private final XSSFSheet sheet;

	private final XSSFCellStyle title;

	private final XSSFCellStyle name;

	private final XSSFCellStyle plain;

	private final XSSFCellStyle holiday;

	private final XSSFCellStyle onCall;

	private final Map<AssignmentStatus, XSSFCellStyle> statuses = new EnumMap<>(AssignmentStatus.class);

	private int nextRow;

	private MonthSpreadsheet(String sheetName) {
		sheet = workbook.createSheet(sheetName);
		XSSFFont bold = workbook.createFont();
		bold.setBold(true);
		bold.setFontHeightInPoints((short) 12);
		title = workbook.createCellStyle();
		title.setFont(bold);
		name = bordered(null, HorizontalAlignment.LEFT);
		plain = bordered(null, HorizontalAlignment.CENTER);
		holiday = bordered("FFFF00", HorizontalAlignment.CENTER);
		onCall = bordered("8EA9DB", HorizontalAlignment.CENTER);
		statuses.put(AssignmentStatus.WORK, bordered("99FF66", HorizontalAlignment.CENTER));
		statuses.put(AssignmentStatus.OFF, bordered("FF5050", HorizontalAlignment.CENTER));
		XSSFCellStyle away = bordered("D0CECE", HorizontalAlignment.CENTER);
		statuses.put(AssignmentStatus.VACATION, away);
		statuses.put(AssignmentStatus.ABSENCE, away);
	}

	/**
	 * @param names nome de cada pessoa da escala e de cada plantonista do mês
	 */
	static byte[] write(MonthDetailsResponse month, Map<Long, String> names) {
		LocalDate first = month.month().atDay(1);
		String sheetName = SHEET_NAME.format(first);
		var spreadsheet = new MonthSpreadsheet(sheetName.substring(0, 1).toUpperCase(Locale.ROOT)
				+ sheetName.substring(1));
		String heading = "Escala de " + TITLE.format(first);
		return spreadsheet.fill(month, names, month.status() == MonthStatus.DRAFT ? heading + " (rascunho)" : heading);
	}

	private byte[] fill(MonthDetailsResponse month, Map<Long, String> names, String heading) {
		List<Person> people = month.people();
		List<Day> days = month.days();

		title(heading);
		XSSFRow weekdays = sheet.createRow(nextRow++);
		XSSFRow numbers = header("Nome");
		for (int index = 0; index < days.size(); index++) {
			LocalDate date = days.get(index).date();
			text(weekdays, index + 1, WEEKDAYS.get(date.getDayOfWeek()), plain);
			number(numbers, index + 1, date.getDayOfMonth());
		}
		for (Person person : people) {
			XSSFRow row = header(person.name());
			for (int index = 0; index < days.size(); index++) {
				status(row, index + 1, person, days.get(index));
			}
		}

		nextRow++;
		title(ON_CALL);
		Set<Long> onCallPeople = new LinkedHashSet<>();
		days.stream().map(Day::onCallEmployeeId).filter(Objects::nonNull).forEach(onCallPeople::add);
		for (Long employeeId : onCallPeople) {
			XSSFRow row = header(names.get(employeeId));
			for (int index = 0; index < days.size(); index++) {
				boolean onDuty = employeeId.equals(days.get(index).onCallEmployeeId());
				text(row, index + 1, onDuty ? ON_CALL : "", onDuty ? onCall : plain);
			}
		}

		nextRow++;
		title("Fins de semana e feriados");
		XSSFRow labels = sheet.createRow(nextRow++);
		XSSFRow specialNumbers = header("Nome");
		List<XSSFRow> rows = people.stream().map(person -> header(person.name())).toList();
		int column = 1;
		boolean firstSpecial = true;
		for (Day day : days) {
			if (day.holiday() == null && !isWeekend(day.date())) {
				continue;
			}
			// Uma coluna vazia separa cada fim de semana do anterior.
			if (!firstSpecial && day.date().getDayOfWeek() == DayOfWeek.SATURDAY) {
				column++;
			}
			firstSpecial = false;
			text(labels, column, day.holiday() == null ? WEEKDAYS.get(day.date().getDayOfWeek()) : HOLIDAY, plain);
			number(specialNumbers, column, day.date().getDayOfMonth());
			for (int index = 0; index < people.size(); index++) {
				status(rows.get(index), column, people.get(index), day);
			}
			column++;
		}

		int widest = names.values().stream().mapToInt(String::length).max().orElse(0);
		sheet.setColumnWidth(0, Math.clamp(widest + 2, MIN_NAME_WIDTH, MAX_NAME_WIDTH) * 256);
		for (int index = 1; index <= Math.max(days.size(), column); index++) {
			sheet.setColumnWidth(index, DAY_WIDTH * 256);
		}
		sheet.createFreezePane(1, 0);
		// Na impressão, o mês inteiro cabe na largura de uma folha deitada.
		sheet.getPrintSetup().setLandscape(true);
		sheet.getPrintSetup().setFitWidth((short) 1);
		sheet.getPrintSetup().setFitHeight((short) 0);
		sheet.setFitToPage(true);
		return bytes();
	}

	private void title(String text) {
		XSSFCell cell = sheet.createRow(nextRow++).createCell(0);
		cell.setCellValue(text);
		cell.setCellStyle(title);
	}

	/** Linha nova, com o texto na primeira coluna. */
	private XSSFRow header(String text) {
		XSSFRow row = sheet.createRow(nextRow++);
		text(row, 0, text, name);
		return row;
	}

	/** Quem não faz parte da equipe no dia fica com a célula vazia. */
	private void status(XSSFRow row, int column, Person person, Day day) {
		AssignmentStatus status = day.assignments()
			.stream()
			.filter(assignment -> assignment.employeeId().equals(person.employeeId()))
			.map(Assignment::status)
			.findFirst()
			.orElse(null);
		if (status == null) {
			text(row, column, "", plain);
		}
		else if (status == AssignmentStatus.OFF && day.holiday() != null) {
			text(row, column, HOLIDAY, holiday);
		}
		else {
			text(row, column, STATUS_TEXT.get(status), statuses.get(status));
		}
	}

	private static void text(XSSFRow row, int column, String text, XSSFCellStyle style) {
		XSSFCell cell = row.createCell(column);
		cell.setCellValue(text);
		cell.setCellStyle(style);
	}

	private void number(XSSFRow row, int column, int value) {
		XSSFCell cell = row.createCell(column);
		cell.setCellValue(value);
		cell.setCellStyle(plain);
	}

	private XSSFCellStyle bordered(String fill, HorizontalAlignment alignment) {
		XSSFCellStyle style = workbook.createCellStyle();
		XSSFColor gray = color("808080");
		style.setBorderTop(BorderStyle.THIN);
		style.setBorderBottom(BorderStyle.THIN);
		style.setBorderLeft(BorderStyle.THIN);
		style.setBorderRight(BorderStyle.THIN);
		style.setTopBorderColor(gray);
		style.setBottomBorderColor(gray);
		style.setLeftBorderColor(gray);
		style.setRightBorderColor(gray);
		style.setAlignment(alignment);
		if (fill != null) {
			style.setFillForegroundColor(color(fill));
			style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
		}
		return style;
	}

	private static XSSFColor color(String hex) {
		// Com o canal alfa: sem ele, alguns programas mostram a cor transparente.
		return new XSSFColor(new byte[] { (byte) 0xFF, (byte) Integer.parseInt(hex.substring(0, 2), 16),
				(byte) Integer.parseInt(hex.substring(2, 4), 16), (byte) Integer.parseInt(hex.substring(4), 16) },
				null);
	}

	private static boolean isWeekend(LocalDate date) {
		return date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
	}

	private byte[] bytes() {
		try (workbook; var output = new ByteArrayOutputStream()) {
			workbook.write(output);
			return output.toByteArray();
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
