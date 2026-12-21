package ar.com.rayitodesol.cobranzas.arca;

import org.w3c.dom.Document;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.function.UnaryOperator;

/** Autenticación contra WSAA. {@code loginCms} recibe el pedido firmado y devuelve el XML de ARCA. */
public final class Wsaa {

	private final CmsSigner signer;
	private final UnaryOperator<String> loginCms;

	public Wsaa(CmsSigner signer, UnaryOperator<String> loginCms) {
		this.signer = signer;
		this.loginCms = loginCms;
	}

	public AccessTicket login(String service) {
		return parse(loginCms.apply(signer.sign(request(service, Instant.now()))));
	}

	static String request(String service, Instant now) {
		Instant base = now.truncatedTo(ChronoUnit.SECONDS);
		return """
				<?xml version="1.0" encoding="UTF-8"?>
				<loginTicketRequest version="1.0">
				<header><uniqueId>%d</uniqueId><generationTime>%s</generationTime><expirationTime>%s</expirationTime></header>
				<service>%s</service>
				</loginTicketRequest>
				""".formatted(base.getEpochSecond(), time(base.minus(10, ChronoUnit.MINUTES)),
				time(base.plus(10, ChronoUnit.MINUTES)), service);
	}

	private static String time(Instant instant) {
		return instant.atOffset(ZoneOffset.ofHours(-3)).toString();
	}

	static AccessTicket parse(String xml) {
		try {
			DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
			factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
			factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
			Document document = factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
			return new AccessTicket(text(document, "token"), text(document, "sign"),
					OffsetDateTime.parse(text(document, "expirationTime")).toInstant());
		}
		catch (Exception e) {
			throw new IllegalStateException("La respuesta de WSAA no se pudo leer", e);
		}
	}

	private static String text(Document document, String tag) {
		return document.getElementsByTagName(tag).item(0).getTextContent().trim();
	}
}
