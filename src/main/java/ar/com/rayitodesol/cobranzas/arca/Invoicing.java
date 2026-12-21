package ar.com.rayitodesol.cobranzas.arca;

import ar.com.rayitodesol.cobranzas.arca.wsfe.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.stream.Collectors;

/** Emisión de una factura C de servicios a consumidor final contra WSFEv1. */
public final class Invoicing {

	static final int FACTURA_C = 11;
	private static final int SERVICES = 2;
	private static final int ANONYMOUS_DOCUMENT = 99;
	private static final int FINAL_CONSUMER = 5;

	public record Result(long number, String cae, String caeExpiresOn) {
	}

	private final ServiceSoap wsfe;
	private final long cuit;
	private final int pointOfSale;

	public Invoicing(ServiceSoap wsfe, long cuit, int pointOfSale) {
		this.wsfe = wsfe;
		this.cuit = cuit;
		this.pointOfSale = pointOfSale;
	}

	/** {@code amount} en pesos. El período facturado es el mes de {@code date}. */
	public Result issue(AccessTicket ticket, long amount, LocalDate date) {
		FEAuthRequest auth = new FEAuthRequest();
		auth.setToken(ticket.token());
		auth.setSign(ticket.sign());
		auth.setCuit(cuit);

		FERecuperaLastCbteResponse last = wsfe.feCompUltimoAutorizado(auth, pointOfSale, FACTURA_C);
		check(last.getErrors());
		long number = last.getCbteNro() + 1L;

		FECAECabRequest header = new FECAECabRequest();
		header.setCantReg(1);
		header.setPtoVta(pointOfSale);
		header.setCbteTipo(FACTURA_C);

		BigDecimal total = BigDecimal.valueOf(amount);
		FECAEDetRequest detail = new FECAEDetRequest();
		detail.setConcepto(SERVICES);
		detail.setDocTipo(ANONYMOUS_DOCUMENT);
		detail.setDocNro(0);
		detail.setCbteDesde(number);
		detail.setCbteHasta(number);
		detail.setCbteFch(format(date));
		detail.setFchServDesde(format(date.withDayOfMonth(1)));
		detail.setFchServHasta(format(date.withDayOfMonth(date.lengthOfMonth())));
		detail.setFchVtoPago(format(date));
		detail.setImpTotal(total);
		detail.setImpNeto(total);
		detail.setImpTotConc(BigDecimal.ZERO);
		detail.setImpOpEx(BigDecimal.ZERO);
		detail.setImpIVA(BigDecimal.ZERO);
		detail.setImpTrib(BigDecimal.ZERO);
		detail.setMonId("PES");
		detail.setMonCotiz(BigDecimal.ONE);
		detail.setCondicionIVAReceptorId(FINAL_CONSUMER);

		ArrayOfFECAEDetRequest details = new ArrayOfFECAEDetRequest();
		details.getFECAEDetRequest().add(detail);
		FECAERequest request = new FECAERequest();
		request.setFeCabReq(header);
		request.setFeDetReq(details);

		FECAEResponse response = wsfe.fecaeSolicitar(auth, request);
		check(response.getErrors());
		FECAEDetResponse result = response.getFeDetResp().getFECAEDetResponse().getFirst();
		if (!"A".equals(result.getResultado())) {
			String notes = result.getObservaciones() == null ? "" : result.getObservaciones().getObs().stream()
					.map(o -> o.getCode() + " " + o.getMsg()).collect(Collectors.joining("; "));
			throw new IllegalStateException("ARCA rechazó la factura: " + notes);
		}
		return new Result(number, result.getCAE(), result.getCAEFchVto());
	}

	private static void check(ArrayOfErr errors) {
		if (errors != null && !errors.getErr().isEmpty()) {
			throw new IllegalStateException("ARCA devolvió un error: " + errors.getErr().stream()
					.map(e -> e.getCode() + " " + e.getMsg()).collect(Collectors.joining("; ")));
		}
	}

	private static String format(LocalDate date) {
		return date.format(DateTimeFormatter.BASIC_ISO_DATE);
	}
}
