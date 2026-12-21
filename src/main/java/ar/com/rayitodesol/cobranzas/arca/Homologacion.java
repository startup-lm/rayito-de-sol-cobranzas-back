package ar.com.rayitodesol.cobranzas.arca;

import ar.com.rayitodesol.cobranzas.arca.wsaa.LoginCMS;
import ar.com.rayitodesol.cobranzas.arca.wsaa.LoginFault_Exception;
import ar.com.rayitodesol.cobranzas.arca.wsfe.ServiceSoap;
import org.apache.cxf.jaxws.JaxWsProxyFactoryBean;

/** Direcciones de prueba de ARCA. Van fijas para no apuntar a producción por configuración. */
public final class Homologacion {

	private static final String WSAA = "https://wsaahomo.afip.gov.ar/ws/services/LoginCms";
	private static final String WSFE = "https://wswhomo.afip.gov.ar/wsfev1/service.asmx";

	private Homologacion() {
	}

	public static Wsaa wsaa(CmsSigner signer) {
		LoginCMS port = port(LoginCMS.class, WSAA);
		return new Wsaa(signer, request -> {
			try {
				return port.loginCms(request);
			}
			catch (LoginFault_Exception e) {
				throw new IllegalStateException("ARCA rechazó el acceso: " + e.getMessage(), e);
			}
		});
	}

	public static ServiceSoap wsfe() {
		return port(ServiceSoap.class, WSFE);
	}

	private static <T> T port(Class<T> type, String address) {
		JaxWsProxyFactoryBean factory = new JaxWsProxyFactoryBean();
		factory.setServiceClass(type);
		factory.setAddress(address);
		return factory.create(type);
	}
}
