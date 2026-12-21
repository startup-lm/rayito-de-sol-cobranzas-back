package ar.com.rayitodesol.cobranzas.domain.tax;

/** Validación del dígito verificador de un CUIT. */
public final class Cuit {

	private static final int[] WEIGHTS = { 5, 4, 3, 2, 7, 6, 5, 4, 3, 2 };

	private Cuit() {
	}

	/** Recibe los 11 dígitos, sin guiones. */
	public static boolean isValid(String cuit) {
		if (cuit == null || !cuit.matches("[0-9]{11}")) {
			return false;
		}
		int sum = 0;
		for (int i = 0; i < WEIGHTS.length; i++) {
			sum += (cuit.charAt(i) - '0') * WEIGHTS[i];
		}
		int check = (11 - sum % 11) % 11;
		return check < 10 && check == cuit.charAt(10) - '0';
	}
}
