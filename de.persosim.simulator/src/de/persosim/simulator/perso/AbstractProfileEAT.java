package de.persosim.simulator.perso;

import java.nio.charset.StandardCharsets;

import de.persosim.simulator.cardobjects.CardFile;
import de.persosim.simulator.cardobjects.DedicatedFile;
import de.persosim.simulator.cardobjects.ElementaryFile;
import de.persosim.simulator.cardobjects.FileIdentifier;
import de.persosim.simulator.cardobjects.ShortFileIdentifier;
import de.persosim.simulator.crypto.CryptoUtil;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.seccondition.SecCondition;
import de.persosim.simulator.tlv.Asn1;
import de.persosim.simulator.tlv.ConstructedTlvDataObject;
import de.persosim.simulator.tlv.PrimitiveTlvDataObject;
import de.persosim.simulator.tlv.TlvTag;
import de.persosim.simulator.utils.HexString;

/**
 * Common base of all profiles of an elektronischer Aufenthaltstitel (eAT).
 * <p>
 * Two things separate them from the nPA profiles. They carry the data groups DG19 (Nebenbestimmungen I) and
 * DG20 (Nebenbestimmungen II), which exist on a residence permit only. {@link AbstractProfile} creates
 * neither, so both are created here, in the structure {@link DefaultPersonalization} writes for them. And their PUK
 * carries its own reset retry counter, so the "Reset Counter" of the Credentials view shows how often the PUK may
 * still be used.
 * <p>
 * Everything an eAT profile does not set itself lives here: the expiry date, the signed security files
 * (EF.CardAccess/CardSecurity/ChipSecurity) and the CA/RI key material. These belong together (EF.CardSecurity and
 * EF.ChipSecurity carry the public keys of the key pairs built below), so they must only be replaced as one set.
 * <p>
 * {@link #setPersoDataContainer()} leaves the MRZ alone: a concrete profile sets its own values on top of this
 * one's and then calls {@link #updateMrz(PersonalizationDataContainer)}, which needs those values (document type,
 * date of birth, nationality) to be in place.
 */
public abstract class AbstractProfileEAT extends AbstractProfile {

    /** Until when the documents are valid (expiry date) */
    private static final String VALID_UNTIL = "20350630";

    /*
     * The two residence-permit data groups DG19/DG20 are the concrete profile's business, and it is the one place
     * where all three states a terminal has to distinguish are produced (TR-03110 makes the content free text, so a
     * placeholder is honest here):
     *
     *   setDg19PlainData("LOREM IPSUM")  the data group is there and carries that text
     *   setDg19PlainData("")             the data group is there and is empty
     *   not set at all                   the data group does not exist and SELECT is answered with 6A82
     *
     * The last case is why this class sets neither text: an unset value must stay unset, so addResidencePermit
     * below creates no file for it. Which profile carries what is listed in the class comment of each ProfileAT0n.
     */

    /**
     * Fills the container with what every eAT profile shares. A concrete profile calls this first and then
     * sets its own values, so it can override any of them.
     */
    @Override
    public void setPersoDataContainer() {
        persoDataContainer = PersonalizationDataContainer.getDefaultContainer();
        persoDataContainer.setDg3PlainData(VALID_UNTIL);
        persoDataContainer.setEfCardAccess("318201103012060A04007F0007020204020202010202010D300D060804007F00070202020201023012060A04007F0007020203020202010302012A301C060904007F000702020302300C060704007F0007010202010D02012A3012060A04007F00070202030202020102020129301C060904007F000702020302300C060704007F0007010202010D020129303E060804007F000702020831323012060A04007F0007020203020202010202012D301C060904007F000702020302300C060704007F0007010202010D02012D301B060B04007F000702020B010203300902010102010002010102012A302A060804007F0007020206161E687474703A2F2F6273692E62756E642E64652F6369662F6E70612E786D6C");
        persoDataContainer.setEfCardSecurity(getEfCardSecurity());
        persoDataContainer.setEfChipSecurity(getEfChipSecurity());
        addKeyMaterial();
    }

    /**
     * Builds the MRZ from the values of the profile. Called by the concrete profile after it has set them.
     * The MRZ carries the document type, the date of birth, the expiry date and the nationality, so it can
     * only be built once those are in the container.
     *
     * @param persoDataContainer the container holding this profile's values
     */
    protected abstract void updateMrz(PersonalizationDataContainer persoDataContainer);

    /**
     * EF.ChipSecurity differs from profile to profile: its EIDSecurityInfo hashes every data group of the eID
     * application, and DG19/DG20 differ from profile to profile (one carries a text, the next is empty, a third
     * does not have the data group at all). EF.CardAccess is the same for all five and stays above.
     *
     * @return the content of EF.ChipSecurity of this profile, hex encoded
     */
    protected abstract String getEfChipSecurity();

    /**
     * EF.CardSecurity has the same content in all five profiles, but each profile was signed on its own, so the
     * signatures differ.
     *
     * @return the content of EF.CardSecurity of this profile, hex encoded
     */
    protected abstract String getEfCardSecurity();

    /**
     * Adds the profile's own two Restricted Identification key pairs: key 1 is the Sperrmerkmal, key 2 the
     * Pseudonym (privileged). Every profile has its own pair, because the sector-specific identifier a terminal
     * computes is derived from them. Two cards sharing them would be indistinguishable.
     */
    protected abstract void addRiKeyMaterial();

    /**
     * The CA key pairs (EF.CardSecurity and EF.ChipSecurity above carry their public keys, so they form one set)
     * and, through {@link #addRiKeyMaterial()}, the profile's own RI keys.
     */
    private void addKeyMaterial() {
        // unprivileged CA key
        persoDataContainer.addCaKeyPair(CryptoUtil.reconstructKeyPair(13,
                HexString.toByteArray("0419D4B7447788B0E1993DB35500999627E739A4E5E35F02D8FB07D6122E76567F17758D7A3AA6943EF23E5E2909B3E8B31BFAA4544C2CBF1FB487F31FF239C8F8"),
                HexString.toByteArray("A07EB62E891DAA84643E0AFCC1AF006891B669B8F51E379477DBEAB8C987A610")),
                41, false);

        // privileged CA key
        persoDataContainer.addCaKeyPair(CryptoUtil.reconstructKeyPair(13,
                HexString.toByteArray("041AC6CAE884A6C2B8461404150F54CD1150B21E862A4E5F21CE34290C741104BD1BF31ED91E085D7C630E8B4D10A8AE22BBB2898B44B52EA0F4CDADCF57CFBA25"),
                HexString.toByteArray("763B6BBF8A7DFC5DAB3205791BA64D211BBC4E8A5C531C77488792C508BD3D1E")),
                45, true);

        // The RI keys belong to the concrete profile: a sector-specific identifier is derived from them, so
        // no two cards may share a pair.
        addRiKeyMaterial();
    }

    @Override
    protected void addEidDg19(DedicatedFile eIdAppl) throws AccessDeniedException {
        initPersonalizationDataContainer();
        addResidencePermit(eIdAppl, 19, 0x0113, 0x13, (byte) 0x73, persoDataContainer.getDg19PlainData());
    }

    @Override
    protected void addEidDg20(DedicatedFile eIdAppl) throws AccessDeniedException {
        initPersonalizationDataContainer();
        addResidencePermit(eIdAppl, 20, 0x0114, 0x14, (byte) 0x74, persoDataContainer.getDg20PlainData());
    }

    /**
     * Creates one of the two residence-permit data groups.
     *
     * @param dgNumber
     *            the data group's number, which decides its access conditions
     * @param fileIdentifier
     *            the file identifier of the data group
     * @param shortFileIdentifier
     *            the short file identifier of the data group
     * @param tag
     *            the data group's application tag
     * @param text
     *            the text the data group carries. An empty string gives it empty but present, and
     *            {@code null} means the data group is not created at all
     */
    private void addResidencePermit(DedicatedFile eIdAppl, int dgNumber, int fileIdentifier,
            int shortFileIdentifier, byte tag, String text) throws AccessDeniedException {
        if (text == null) {
            // Without a text the data group does not exist on this card. Creating it empty would hide the
            // difference between "there but empty" and "not there", which a terminal has to distinguish, and which
            // regularly occurs for the document types AF/AS.
            return;
        }

        ConstructedTlvDataObject dgTlv = new ConstructedTlvDataObject(new TlvTag(tag));
        // The text as the free-text choice. An empty string gives the data group empty but present.
        ConstructedTlvDataObject freeText = new ConstructedTlvDataObject(new TlvTag((byte) 0xA1));
        freeText.addTlvDataObject(new PrimitiveTlvDataObject(new TlvTag(Asn1.UNIVERSAL_UTF8_STRING),
                text.getBytes(StandardCharsets.UTF_8)));
        dgTlv.addTlvDataObject(freeText);

        CardFile dataGroup = new ElementaryFile(new FileIdentifier(fileIdentifier),
                new ShortFileIdentifier(shortFileIdentifier), dgTlv.toByteArray(),
                getAccessRightReadEidDg(dgNumber), getAccessRightUpdateEidDg(dgNumber), SecCondition.DENIED);
        eIdAppl.addChild(dataGroup);
    }
}
