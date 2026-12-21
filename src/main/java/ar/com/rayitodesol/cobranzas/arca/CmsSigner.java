package ar.com.rayitodesol.cobranzas.arca;

import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
import org.bouncycastle.openssl.PEMKeyPair;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.PrivateKey;
import java.util.Base64;
import java.util.List;

/** Firma el pedido de acceso en formato CMS, como lo exige WSAA. */
public final class CmsSigner {

	private final X509CertificateHolder certificate;
	private final PrivateKey key;

	private CmsSigner(X509CertificateHolder certificate, PrivateKey key) {
		this.certificate = certificate;
		this.key = key;
	}

	public static CmsSigner fromPem(Path certificateFile, Path keyFile) {
		Object certificate = read(certificateFile);
		Object key = read(keyFile);
		try {
			PrivateKeyInfo info = switch (key) {
				case PEMKeyPair pair -> pair.getPrivateKeyInfo();
				case PrivateKeyInfo plain -> plain;
				default -> throw new IllegalStateException("La clave debe ser PEM sin contraseña");
			};
			if (!(certificate instanceof X509CertificateHolder holder)) {
				throw new IllegalStateException("El certificado no es un PEM X.509");
			}
			return new CmsSigner(holder, new JcaPEMKeyConverter().getPrivateKey(info));
		}
		catch (IOException e) {
			throw new IllegalStateException("No se pudo leer la clave", e);
		}
	}

	private static Object read(Path file) {
		try (Reader reader = Files.newBufferedReader(file); PEMParser parser = new PEMParser(reader)) {
			return parser.readObject();
		}
		catch (IOException e) {
			throw new IllegalStateException("No se pudo leer " + file, e);
		}
	}

	/** Devuelve el contenido firmado, con el texto incluido, en Base64. */
	public String sign(String content) {
		try {
			CMSSignedDataGenerator generator = new CMSSignedDataGenerator();
			generator.addSignerInfoGenerator(
					new JcaSignerInfoGeneratorBuilder(new JcaDigestCalculatorProviderBuilder().build())
							.build(new JcaContentSignerBuilder("SHA256withRSA").build(key), certificate));
			generator.addCertificates(new JcaCertStore(List.of(certificate)));
			byte[] signed = generator
					.generate(new CMSProcessableByteArray(content.getBytes(StandardCharsets.UTF_8)), true)
					.getEncoded();
			return Base64.getEncoder().encodeToString(signed);
		}
		catch (Exception e) {
			throw new IllegalStateException("No se pudo firmar el pedido a ARCA", e);
		}
	}
}
