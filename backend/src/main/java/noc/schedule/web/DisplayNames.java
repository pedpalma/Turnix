package noc.schedule.web;

import java.text.Normalizer;
import java.util.regex.Pattern;

/** Regras dos nomes digitados que aparecem nas telas. */
public final class DisplayNames {

	public static final int MAX_LENGTH = 60;

	private static final Pattern SPACES = Pattern.compile("[\\s\\p{Z}]+");

	/** Caracteres de controle e invisíveis, que fariam dois nomes diferentes parecerem iguais. */
	private static final Pattern INVISIBLE = Pattern.compile("\\p{C}");

	private DisplayNames() {
	}

	public static String normalize(String name) {
		if (name == null) {
			return "";
		}
		// O mesmo acento pode vir de duas formas, conforme o aparelho.
		return Normalizer.normalize(SPACES.matcher(name).replaceAll(" "), Normalizer.Form.NFC).strip();
	}

	/** @return a mensagem para a tela, ou null se o nome já normalizado puder ser usado */
	public static String problemWith(String name) {
		if (name.isEmpty()) {
			return "Informe o nome.";
		}
		if (name.length() > MAX_LENGTH) {
			return "O nome é longo demais.";
		}
		return hasInvisible(name) ? "O nome tem caracteres que não podem ser usados." : null;
	}

	public static boolean hasInvisible(String text) {
		return INVISIBLE.matcher(text).find();
	}

}
