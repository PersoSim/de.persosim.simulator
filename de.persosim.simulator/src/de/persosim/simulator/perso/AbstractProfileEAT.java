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

    /** Initial value of the PUK's own reset retry counter. */
    private static final int PUK_RESET_RETRY_COUNTER = 10;

    /** Until when the documents are valid (expiry date) */
    private static final String VALID_UNTIL = "20350630";

    /*
     * The two residence-permit data groups DG19/DG20 are the concrete profile's business, and it is the one place
     * where all three states a terminal has to distinguish are produced (TR-03110 makes the content free text, so a
     * placeholder is honest here):
     *
     *   setDg19PlainData("Lorem ipsum")  the data group is there and carries that text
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
        persoDataContainer.setEfCardSecurity("3082098C06092A864886F70D010702A082097D30820979020103310F300D0609608648016503040202050030820380060804007F0007030201A08203720482036E3182036A3012060A04007F0007020204020202010202010D300D060804007F00070202020201023017060A04007F0007020205020330090201010201010101003019060904007F000702020502300C060704007F0007010202010D3017060A04007F0007020205020330090201010201020101FF3012060A04007F0007020203020202010302012A301C060904007F000702020302300C060704007F0007010202010D02012A3012060A04007F00070202030202020102020129301C060904007F000702020302300C060704007F0007010202010D0201293062060904007F0007020201023052300C060704007F0007010202010D0342000419D4B7447788B0E1993DB35500999627E739A4E5E35F02D8FB07D6122E76567F17758D7A3AA6943EF23E5E2909B3E8B31BFAA4544C2CBF1FB487F31FF239C8F8020129303E060804007F000702020831323012060A04007F0007020203020202010202012D301C060904007F000702020302300C060704007F0007010202010D02012D301B060B04007F000702020B010203300902010102010002010102012A308201A5060A04007F000702020103023082018D3082018930820141060904007F000701010203308201323081EC06072A8648CE3D02013081E0020101302C06072A8648CE3D0101022100A9FB57DBA1EEA9BC3E660A909D838D726E3BF623D52620282013481D1F6E5377304404207D5A0975FC2C3057EEF67530417AFFE7FB8055C126DC5C6CE94A4B44F330B5D9042026DC5C6CE94A4B44F330B5D9BBD77CBF958416295CF7E1CE6BCCDC18FF8C07B60441048BD2AEB9CB7E57CB2C4B482FFC81B7AFB9DE27E1E3BD23C23A4453BD9ACE3262547EF835C3DAC4FD97F8461A14611DC9C27745132DED8E545C1D54C72F046997022100A9FB57DBA1EEA9BC3E660A909D838D718C397AA3B561A6F7901E0E82974856A7020101044104320B7738C30B2762A52698F75B5DABFE8585907E120B53F8DD5ECA54D6CE8CD9719E05CAB1747BB54364B107B0E51AD392DDA05B94C155B537294367EFB9C212034200046CB478312B534B260CD1FB4D8925284321107E8CD141ACBD6EB771E9AE674E9A4FB157F1B9B0E0082E7B749B2AE38A18A6B7AA7068D2F8A4912DE84A2017BAB2300681010D82012A302A060804007F0007020206161E687474703A2F2F6273692E62756E642E64652F6369662F6E70612E786D6CA08204A4308204A030820405A00302010202020577300A06082A8648CE3D0403043046310B3009060355040613024445310D300B060355040A0C0462756E64310C300A060355040B0C03627369311A301806035504030C115445535420637363612D6765726D616E79301E170D3235303730333131303232335A170D3336303230333233353935395A305C310B3009060355040613024445310C300A060355040A0C03425349310D300B06035504051304303134323130302E06035504030C275445535420446F63756D656E74205369676E6572204964656E7469747920446F63756D656E7473308201B53082014D06072A8648CE3D020130820140020101303C06072A8648CE3D01010231008CB91E82A3386D280F5D6F7E50E641DF152F7109ED5456B412B1DA197FB71123ACD3A729901D1A71874700133107EC53306404307BC382C63D8C150C3C72080ACE05AFA0C2BEA28E4FB22787139165EFBA91F90F8AA5814A503AD4EB04A8C7DD22CE2826043004A8C7DD22CE28268B39B55416F0447C2FB77DE107DCD2A62E880EA53EEB62D57CB4390295DBC9943AB78696FA504C110461041D1C64F068CF45FFA2A63A81B7C13F6B8847A3E77EF14FE3DB7FCAFE0CBD10E8E826E03436D646AAEF87B2E247D4AF1E8ABE1D7520F9C2A45CB1EB8E95CFD55262B70B29FEEC5864E19C054FF99129280E4646217791811142820341263C53150231008CB91E82A3386D280F5D6F7E50E641DF152F7109ED5456B31F166E6CAC0425A7CF3AB6AF6B7FC3103B883202E90465650201010362000435AC96F31D28682FB1A74D6F673D0DD9F7E58A75082F1547022592505CF42C7AC8A9E975C920310D2986D9CA45EE61605BB400670B7EB93943DA32BCE9E2A423FE79C6BB326DA5F9980D878FE8C90AADB591A4BA2B02A6F92385A78718115438A382016D30820169301F0603551D23041830168014567405ABD7A307903568483837E23A0477E08EE1301D0603551D0E04160414F340E79B5D04D4855FF0AF4042830D2C8BF37BA1300E0603551D0F0101FF040403020780302B0603551D1004243022800F32303235303730333131303232335A810F32303236303230333233353935395A30160603551D20040F300D300B060904007F000703010101302D0603551D1104263024821262756E646573647275636B657265692E6465A40E300C310A300806035504070C014430510603551D12044A30488118637363612D6765726D616E79406273692E62756E642E6465861C68747470733A2F2F7777772E6273692E62756E642E64652F63736361A40E300C310A300806035504070C01443019060767810801010602040E300C02010031071301411302494430350603551D1F042E302C302AA028A0268624687474703A2F2F7777772E6273692E62756E642E64652F746573745F637363615F63726C300A06082A8648CE3D0403040381880030818402405A3F0694379D4243305A1AF74C4E9C289EA1C8ED762CDD92F52970010FBC97ECF17EF298B4E93B36368B4B3B1D516885A6FE1A65B5B8C75122D102B3AC9400BF02403B264B0813AA33012C1C8E630C687BD659806327D11077D3FD6257D24FBB03FF181C7614D198C607DA2DF8E30FFF82271D6D22DCF1077AC1E23E068FC92910C33182013530820131020101304C3046310B3009060355040613024445310D300B060355040A0C0462756E64310C300A060355040B0C03627369311A301806035504030C115445535420637363612D6765726D616E7902020577300D06096086480165030402020500A05A301706092A864886F70D010903310A060804007F0007030201303F06092A864886F70D0109043132043061D048005BA526920ACC4028F44E156621BC8F37637ED960C02867C3602BADB2C835CEA67A0268228B5EB923B477A2B3300A06082A8648CE3D0403030467306502307472A1EA145868AF3CC10105D9A038E0367862CCB0170F3676E8F029F097242A073E88E95E159F8500E44E42A5B329BC0231008C6FBCB8D6D9AC372BA380D167ADAE91FAE229B58929EB4B60B301C2847CEC8C0C935B186A00838FDCE111F0EBA71D00");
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
     * Adds the profile's own two Restricted Identification key pairs: key 1 is the Sperrmerkmal, key 2 the
     * Pseudonym (privileged). Every profile has its own pair, because the sector-specific identifier a terminal
     * computes is derived from them. Two cards sharing them would be indistinguishable.
     */
    /**
     * EF.ChipSecurity is the only security EF an eAT profile cannot share: its EIDSecurityInfo hashes every data
     * group of the eID application, and DG19/DG20 differ from profile to profile (one carries a text, the next is
     * empty, a third does not have the data group at all). EF.CardAccess and EF.CardSecurity are the same for all
     * five and stay above.
     *
     * @return the content of EF.ChipSecurity of this profile, hex encoded
     */
    protected abstract String getEfChipSecurity();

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

    @Override
    protected int getPukResetRetryCounter() {
        return PUK_RESET_RETRY_COUNTER;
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
        freeText.addTlvDataObject(new PrimitiveTlvDataObject(new TlvTag(Asn1.UNIVERSAL_UTF8String),
                text.getBytes(StandardCharsets.UTF_8)));
        dgTlv.addTlvDataObject(freeText);

        CardFile dataGroup = new ElementaryFile(new FileIdentifier(fileIdentifier),
                new ShortFileIdentifier(shortFileIdentifier), dgTlv.toByteArray(),
                getAccessRightReadEidDg(dgNumber), getAccessRightUpdateEidDg(dgNumber), SecCondition.DENIED);
        eIdAppl.addChild(dataGroup);
    }
}
