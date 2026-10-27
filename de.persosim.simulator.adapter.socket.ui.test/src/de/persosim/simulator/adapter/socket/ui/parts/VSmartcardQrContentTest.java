package de.persosim.simulator.adapter.socket.ui.parts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/**
 * Tests the content of the vsmartcard QR code: {@code vicc://<host>:<port>}, the host without the zone of an IPv6
 * address, and which address of an interface is chosen for it. Needs no display and no network. The addresses are
 * literals.
 */
public class VSmartcardQrContentTest {

	@Test
	public void testAnIpv4AddressIsTakenAsItIs() {
		assertEquals("vicc://192.168.1.4:35963", ConfigVSmartcardComposite.qrContent("192.168.1.4", "35963"));
	}

	@Test
	public void testAnIpv6AddressWithoutZoneIsTakenAsItIs() {
		assertEquals("vicc://2001:db8:0:0:0:0:0:1:35963",
				ConfigVSmartcardComposite.qrContent("2001:db8:0:0:0:0:0:1", "35963"));
	}

	/** Windows names the zone by the interface index, Linux and macOS by the interface name. */
	@Test
	public void testTheZoneIsCutOffWhateverItIsCalled() {
		for (String zone : new String[] { "%5", "%eth0", "%en0", "%wlan1", "%" }) {
			assertEquals("zone " + zone, "vicc://fe80::208:74ff:feda:625c:35963",
					ConfigVSmartcardComposite.qrContent("fe80::208:74ff:feda:625c" + zone, "35963"));
		}
	}

	/** The form Java's own getHostAddress() gives for a link-local address. */
	@Test
	public void testTheZoneOfJavasNotationIsCutOff() {
		assertEquals("vicc://fe80:0:0:0:208:74ff:feda:625c:35963",
				ConfigVSmartcardComposite.qrContent("fe80:0:0:0:208:74ff:feda:625c%eth0", "35963"));
	}

	private static List<InetAddress> addresses(String... literals) throws UnknownHostException {
		List<InetAddress> result = new ArrayList<>();
		for (String literal : literals) {
			result.add(InetAddress.getByName(literal));
		}
		return result;
	}

	@Test
	public void testIpv4ComesFirst() throws UnknownHostException {
		assertEquals(InetAddress.getByName("192.168.1.4"), ConfigVSmartcardComposite
				.preferredAddress(addresses("fe80::208:74ff:feda:625c", "2001:db8::1", "192.168.1.4")));
	}

	@Test
	public void testAGlobalIpv6AddressComesBeforeALinkLocalOne() throws UnknownHostException {
		assertEquals(InetAddress.getByName("2001:db8::1"),
				ConfigVSmartcardComposite.preferredAddress(addresses("fe80::208:74ff:feda:625c", "2001:db8::1")));
	}

	/** A unique local address (fd00::/8) is no link-local one: it needs no zone and is routed. */
	@Test
	public void testAUniqueLocalAddressCounts() throws UnknownHostException {
		assertEquals(InetAddress.getByName("fd12:3456:789a::1"),
				ConfigVSmartcardComposite.preferredAddress(addresses("fe80::1", "fd12:3456:789a::1")));
	}

	/** An interface with only link-local IPv6 has no address the phone can reach, so it is not offered. */
	@Test
	public void testOnlyLinkLocalMeansNoAddress() throws UnknownHostException {
		assertNull(ConfigVSmartcardComposite.preferredAddress(addresses("fe80::208:74ff:feda:625c", "fe80::1")));
		assertNull(ConfigVSmartcardComposite.preferredAddress(addresses()));
	}

	/** Among addresses of the same kind the interface's own order decides. */
	@Test
	public void testTheOrderOfTheInterfaceIsKeptWithinAKind() throws UnknownHostException {
		assertEquals(InetAddress.getByName("10.0.0.2"),
				ConfigVSmartcardComposite.preferredAddress(addresses("2001:db8::1", "10.0.0.2", "10.0.0.1")));
		assertEquals(InetAddress.getByName("2001:db8::2"),
				ConfigVSmartcardComposite.preferredAddress(addresses("2001:db8::2", "2001:db8::1")));
	}
}
