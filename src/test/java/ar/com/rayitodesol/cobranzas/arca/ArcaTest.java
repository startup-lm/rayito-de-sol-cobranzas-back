package ar.com.rayitodesol.cobranzas.arca;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import ar.com.rayitodesol.cobranzas.arca.wsfe.*;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Date;

/** Sin red: certificado generado en la prueba y respuestas de ARCA simuladas. */
class ArcaTest {

	@TempDir Path dir;

	private static final AccessTicket TICKET = new AccessTicket("t", "s", Instant.parse("2027-01-01T00:00:00Z"));

	private Path pem(String name, Object value) throws Exception {
		Path file = dir.resolve(name);
		try (JcaPEMWriter writer = new JcaPEMWriter(Files.newBufferedWriter(file))) {
			writer.writeObject(value);
		}
		return file;
	}

	@Test
	void signsTheRequestWithTheCertificate() throws Exception {
		KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
		generator.initialize(2048);
		KeyPair keys = generator.generateKeyPair();
		X500Name name = new X500Name("CN=prueba");
		var certificate = new JcaX509v3CertificateBuilder(name, BigInteger.ONE, new Date(),
				Date.from(Instant.now().plusSeconds(3600)), name, keys.getPublic())
				.build(new JcaContentSignerBuilder("SHA256withRSA").build(keys.getPrivate()));
		CmsSigner signer = CmsSigner.fromPem(pem("c.crt", certificate), pem("k.key", keys.getPrivate()));

		CMSSignedData signed = new CMSSignedData(Base64.getDecoder().decode(signer.sign("hola")));

		assertEquals("hola", new String((byte[]) signed.getSignedContent().getContent()));
		assertTrue(signed.getSignerInfos().iterator().next()
				.verify(new JcaSimpleSignerInfoVerifierBuilder().build(certificate)));
	}

	@Test
	void buildsTheRequestAndReadsTheTicket() {
		String request = Wsaa.request("wsfe", Instant.parse("2026-12-21T15:00:00Z"));
		assertTrue(request.contains("<service>wsfe</service>"));
		assertTrue(request.contains("<generationTime>2026-12-21T11:50-03:00</generationTime>")
				|| request.contains("<generationTime>2026-12-21T11:50:00-03:00</generationTime>"));

		AccessTicket ticket = Wsaa.parse("""
				<loginTicketResponse><header><expirationTime>2026-12-22T00:00:00.000-03:00</expirationTime></header>
				<credentials><token>abc</token><sign>def</sign></credentials></loginTicketResponse>""");
		assertEquals("abc", ticket.token());
		assertEquals(Instant.parse("2026-12-22T03:00:00Z"), ticket.expiresAt());
		assertFalse(ticket.toString().contains("abc"));
	}

	private ServiceSoap wsfe(String status) {
		ServiceSoap wsfe = mock(ServiceSoap.class);
		FERecuperaLastCbteResponse last = new FERecuperaLastCbteResponse();
		last.setCbteNro(41);
		when(wsfe.feCompUltimoAutorizado(any(), anyInt(), anyInt())).thenReturn(last);
		FECAEDetResponse detail = new FECAEDetResponse();
		detail.setResultado(status);
		detail.setCAE("123");
		detail.setCAEFchVto("20270101");
		ArrayOfFECAEDetResponse details = new ArrayOfFECAEDetResponse();
		details.getFECAEDetResponse().add(detail);
		FECAEResponse response = new FECAEResponse();
		response.setFeDetResp(details);
		when(wsfe.fecaeSolicitar(any(), any())).thenReturn(response);
		return wsfe;
	}

	@Test
	void issuesTheNextInvoiceAndReturnsTheCae() {
		ServiceSoap wsfe = wsfe("A");
		var result = new Invoicing(wsfe, 1L, 1).issue(TICKET, 1000, LocalDate.parse("2027-02-10"));

		assertEquals(new Invoicing.Result(42, "123", "20270101"), result);
		ArgumentCaptor<FECAERequest> sent = ArgumentCaptor.forClass(FECAERequest.class);
		verify(wsfe).fecaeSolicitar(any(), sent.capture());
		var detail = sent.getValue().getFeDetReq().getFECAEDetRequest().getFirst();
		assertEquals(BigDecimal.valueOf(1000), detail.getImpTotal());
		assertEquals("20270228", detail.getFchServHasta());
	}

	@Test
	void failsWhenArcaRejects() {
		var invoicing = new Invoicing(wsfe("R"), 1L, 1);
		assertThrows(IllegalStateException.class, () -> invoicing.issue(TICKET, 1000, LocalDate.parse("2027-02-10")));
	}
}
