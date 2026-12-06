package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.Arrays;
import noc.schedule.account.Account;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class SpreadsheetTests extends AuthTestSupport {

	private static final String MONTHS = "/api/v1/months";

	private static final String GREEN = "FF99FF66";

	private static final String RED = "FFFF5050";

	private static final String GRAY = "FFD0CECE";

	private static final String YELLOW = "FFFFFF00";

	private static final String BLUE = "FF8EA9DB";

	private Cookie admin;

	private Account ana;

	private Account bia;

	@BeforeEach
	void enterAsAdmin() throws Exception {
		createAdmin("admin");
		ana = createEmployee("ana.lima", "Ana");
		bia = createEmployee("bia.reis", "Bia");
		jdbc.update("update employee set start_date = '2026-01-01'");
		// Quinta-feira.
		goTo("2026-12-17");
	}

	@Test
	void followsTheAccessOfTheMonth() throws Exception {
		create("2026-12");
		Cookie employee = sessionOf("ana.lima");
		mockMvc.perform(get(MONTHS + "/2026-12/spreadsheet")).andExpect(status().isUnauthorized());
		download(employee, "2026-12").andExpect(status().isNotFound());
		download(admin, "2027-01").andExpect(status().isNotFound());
		assertThat(text(sheet(admin, "2026-12"), "A1")).isEqualTo("Escala de dezembro de 2026 (rascunho)");

		publish("2026-12");
		download(employee, "2026-12").andExpect(status().isOk())
			.andExpect(header().string("Content-Type",
					"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
			.andExpect(header().string("Content-Disposition", "attachment; filename=\"escala-2026-12.xlsx\""));
		XSSFSheet sheet = sheet(employee, "2026-12");
		assertThat(sheet.getSheetName()).isEqualTo("Dezembro 2026");
		assertThat(text(sheet, "A1")).isEqualTo("Escala de dezembro de 2026");
	}

	@Test
	void hasTheMonthTheOnCallAndTheSpecialDays() throws Exception {
		addHoliday("2027-01-20");
		putOnCall(ana, bia);
		create("2026-12");
		create("2027-01");
		setStatus(ana, "2027-01-01", "WORK");
		setStatus(bia, "2027-01-04", "VACATION");
		setStatus(ana, "2027-01-05", "ABSENCE");

		XSSFSheet sheet = sheet(admin, "2027-01");
		assertThat(sheet.getSheetName()).isEqualTo("Janeiro 2027");
		assertThat(sheet.getPaneInformation().getVerticalSplitPosition()).isEqualTo((short) 1);
		assertThat(sheet.getPrintSetup().getLandscape()).isTrue();
		assertThat(sheet.getPrintSetup().getFitWidth()).isEqualTo((short) 1);

		// O mês: dia da semana, número e uma linha por pessoa.
		assertThat(text(sheet, "B2")).isEqualTo("Sex");
		assertThat(text(sheet, "C2")).isEqualTo("Sáb");
		assertThat(text(sheet, "A3")).isEqualTo("Nome");
		assertThat(number(sheet, "B3")).isEqualTo(1);
		assertThat(number(sheet, "AF3")).isEqualTo(31);
		assertThat(text(sheet, "A4")).isEqualTo("Ana");
		assertThat(text(sheet, "A5")).isEqualTo("Bia");
		assertCell(sheet, "B4", "Trabalha", GREEN);
		assertCell(sheet, "B5", "Feriado", YELLOW);
		assertCell(sheet, "C4", "Folga", RED);
		assertCell(sheet, "E4", "Trabalha", GREEN);
		assertCell(sheet, "E5", "Férias", GRAY);
		assertCell(sheet, "F4", "Ausência", GRAY);
		assertCell(sheet, "U4", "Feriado", YELLOW);

		// O plantão, na ordem em que cada pessoa aparece no mês.
		assertThat(text(sheet, "A7")).isEqualTo("Plantão");
		assertThat(text(sheet, "A8")).isEqualTo("Bia");
		assertThat(text(sheet, "A9")).isEqualTo("Ana");
		assertCell(sheet, "B8", "Plantão", BLUE);
		assertCell(sheet, "B9", "", null);
		assertCell(sheet, "E9", "Plantão", BLUE);
		assertCell(sheet, "E8", "", null);

		// Fins de semana e feriados, com uma coluna vazia antes de cada sábado.
		assertThat(text(sheet, "A11")).isEqualTo("Fins de semana e feriados");
		assertThat(text(sheet, "A13")).isEqualTo("Nome");
		assertThat(text(sheet, "A14")).isEqualTo("Ana");
		assertThat(text(sheet, "B12")).isEqualTo("Feriado");
		assertThat(number(sheet, "B13")).isEqualTo(1);
		assertThat(cell(sheet, "C12")).isNull();
		assertThat(text(sheet, "D12")).isEqualTo("Sáb");
		assertThat(number(sheet, "D13")).isEqualTo(2);
		assertThat(text(sheet, "E12")).isEqualTo("Dom");
		assertThat(text(sheet, "L12")).isEqualTo("Feriado");
		assertThat(number(sheet, "L13")).isEqualTo(20);
		assertThat(number(sheet, "R13")).isEqualTo(31);
		assertThat(cell(sheet, "S13")).isNull();
		assertCell(sheet, "B14", "Trabalha", GREEN);
		assertCell(sheet, "B15", "Feriado", YELLOW);
		assertCell(sheet, "D14", "Folga", RED);
		assertCell(sheet, "L15", "Feriado", YELLOW);
	}

	@Test
	void whoLeftHasNoStatusAfterLeaving() throws Exception {
		create("2026-12");
		goTo("2026-12-22");
		mockMvc.perform(write(post("/api/v1/accounts/" + ana.getId() + "/deactivate"), "").cookie(admin))
			.andExpect(status().isOk());

		XSSFSheet sheet = sheet(admin, "2026-12");
		assertThat(text(sheet, "A4")).isEqualTo("Ana");
		assertCell(sheet, "W4", "Trabalha", GREEN);
		assertCell(sheet, "X4", "", null);
		assertCell(sheet, "X5", "Trabalha", GREEN);
	}

	private void assertCell(XSSFSheet sheet, String reference, String text, String fill) {
		XSSFCell cell = cell(sheet, reference);
		assertThat(cell.getStringCellValue()).as(reference).isEqualTo(text);
		XSSFColor color = cell.getCellStyle().getFillForegroundColorColor();
		assertThat(color == null ? null : color.getARGBHex()).as(reference).isEqualTo(fill);
	}

	private static XSSFCell cell(XSSFSheet sheet, String reference) {
		var position = new CellReference(reference);
		XSSFRow row = sheet.getRow(position.getRow());
		return row == null ? null : row.getCell(position.getCol());
	}

	private static String text(XSSFSheet sheet, String reference) {
		return cell(sheet, reference).getStringCellValue();
	}

	private static int number(XSSFSheet sheet, String reference) {
		return (int) cell(sheet, reference).getNumericCellValue();
	}

	private XSSFSheet sheet(Cookie session, String month) throws Exception {
		byte[] content = download(session, month).andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsByteArray();
		try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(content))) {
			assertThat(workbook.getNumberOfSheets()).isOne();
			return workbook.getSheetAt(0);
		}
	}

	private ResultActions download(Cookie session, String month) throws Exception {
		return mockMvc.perform(get(MONTHS + "/" + month + "/spreadsheet").cookie(session));
	}

	private void create(String month) throws Exception {
		mockMvc.perform(write(post(MONTHS), "{\"month\": \"" + month + "\"}").cookie(admin))
			.andExpect(status().isCreated());
	}

	private void publish(String month) throws Exception {
		mockMvc.perform(write(post(MONTHS + "/" + month + "/publish"), "").cookie(admin)).andExpect(status().isOk());
	}

	private void addHoliday(String date) throws Exception {
		mockMvc.perform(write(post("/api/v1/holidays"), """
				{"date": "%s", "name": "Recesso"}
				""".formatted(date)).cookie(admin)).andExpect(status().isCreated());
	}

	private void putOnCall(Account... order) throws Exception {
		String rotation = mockMvc.perform(get("/api/v1/on-call/rotation").cookie(admin))
			.andReturn()
			.getResponse()
			.getContentAsString();
		mockMvc.perform(write(put("/api/v1/on-call/rotation"), """
				{"seenEmployeeIds": %s, "employeeIds": %s}
				""".formatted(JsonPath.read(rotation, "$.turns[*].employeeId").toString(),
				Arrays.stream(order).map(SpreadsheetTests::id).toList())).cookie(admin))
			.andExpect(status().isOk());
	}

	private void goTo(String date) throws Exception {
		clock.set(Instant.parse(date + "T15:00:00Z"));
		admin = sessionOf("admin");
	}

	private static Long id(Account account) {
		return account.getEmployee().getId();
	}

	private void setStatus(Account account, String date, String status) {
		assertThat(jdbc.update("update assignment set status = ? where employee_id = ? and date = ?::date", status,
				id(account), date))
			.isOne();
	}

}
