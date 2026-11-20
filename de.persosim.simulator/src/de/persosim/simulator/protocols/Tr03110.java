package de.persosim.simulator.protocols;

import de.persosim.simulator.utils.HexString;

/**
 * This interface defines constants unique to the TR-03110 specification.
 * 
 * @author slutters
 *
 */
@SuppressWarnings("java:S1214") // implemented by many protocols, also in other repositories
public interface Tr03110 {
	
//                                                              0x00 itu-t(0)
//                                                                    0x04 identified-organization(4)
//                                                                          0x00 etsi(0)
//                                                                                0x7F reserved(127)
//                                                                                      0x00 etsi-identified-organization(0)
//                                                                                            0x07 7
	public static final Oid id_BSI                              = new GenericOid(HexString.toByteArray("04 00 7F 00 07"));
	
	public static final Oid id_PK                               = new GenericOid(id_BSI, HexString.toByteArray("020201"));

	
	public static final Oid id_CI                               = new GenericOid(id_BSI, HexString.toByteArray("020206"));
	public static final Oid id_eIDSecurity                      = new GenericOid(id_BSI, HexString.toByteArray("020207"));
	public static final Oid id_PT                               = new GenericOid(id_BSI, HexString.toByteArray("020208"));
	
	public static final Oid id_eIDType                               = new GenericOid(id_BSI, HexString.toByteArray("030203"));
	public static final Oid id_cardEIDType                               = new GenericOid(id_eIDType, HexString.toByteArray("01"));
	public static final Oid id_mobileEIDType                               = new GenericOid(id_eIDType, HexString.toByteArray("02"));
	public static final Oid id_mobileEIDType_SECertified                              = new GenericOid(id_mobileEIDType, HexString.toByteArray("01")) { public String getIdString() {return "id-mobileEIDType-SECertified";};};
	public static final Oid id_mobileEIDType_SEEndorsed                              = new GenericOid(id_mobileEIDType, HexString.toByteArray("02")) { public String getIdString() {return "id-mobileEIDType-SEEndorsed";};};
	public static final Oid id_mobileEIDType_HWKeystore                              = new GenericOid(id_mobileEIDType, HexString.toByteArray("03")) { public String getIdString() {return "id-mobileEIDType-HWKeystore";};};
	
	
	public static final byte ID_MRZ = 1;
	public static final byte ID_CAN = 2;
	public static final byte ID_PIN = 3;

	/**
	 * The full number of tries of the eID PIN: three, the third one possible only after the CAN (BSI TR-03110-2,
	 * 2.2.3, and TR-03127, 3.5.3.2). Unblocking with the PUK restores it.
	 */
	public static final int PIN_RETRY_COUNTER = 3;
	public static final byte ID_PUK = 4;
	
	/*--------------------------------------------------------------------------------*/
	/*--------------------------------------------------------------------------------*/
	
	/* Symmetric cipher */
	public static final byte DES3_CBC_CBC                          = (byte) 0x01;
	public static final byte AES_CBC_CMAC_128                      = (byte) 0x02;
	public static final byte AES_CBC_CMAC_192                      = (byte) 0x03;
	public static final byte AES_CBC_CMAC_256                      = (byte) 0x04;
	
	
	/*--------------------------------------------------------------------------------*/
	
	/**
	 * This constant indicates that the associated session is volatile,
	 * i.e. does neither provide an explicit nor implicit identifier and
	 * hence must not be stored on switching session contexts. 
	 */
	public static final int CONTEXT_SESSION_ID_FOR_VOLATILE_SESSIONS = -1;

}
