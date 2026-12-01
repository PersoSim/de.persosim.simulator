package de.persosim.simulator.documents;

/**
 * @author slutters
 *
 * Note: this class is under construction and will only provide basic functionality
 */
public class MrzTD1 extends Mrz {
	/* 3 lines of 30 characters each --> total length: 90 */
	public static final String[] defaultMRZ = new String[]{
		"P<D<<C11T002JM4<<<<<<<<<<<<<<<9608122F2310314D<<<<<<<<<<<<<4MUSTERMANN<<ERIKA<<<<<<<<<<<<<"
	};
	
	public MrzTD1(String mrz) {
		super(mrz);
	}

	@Override
	public String[] getMrzLines() {
		String mrz = getMRZ();
		return new String[] { mrz.substring(0, 30), mrz.substring(30, 60), mrz.substring(60, 90) };
	}
	
	@Override
	protected DocumentFormat getDocumentFormat() {
		String mrz = getMRZ();

		int offsetDocNoEnd = 14; // exclusive
		
		if (mrz.substring(14, 15).equals("<")) {
			// extended document number
			offsetDocNoEnd++;
			for (int i = offsetDocNoEnd; i < 30; i++) {
				if (mrz.substring(i, i+1).equals("<")) break;
				offsetDocNoEnd++;
			}
			final int s = offsetDocNoEnd-1; // point to check digit position
			
			return new DocumentFormat() {
				@Override
				public int getLengthMRZ() {return 90;}

				//first line
				@Override
				public int getOffsetDocType() {return 0;}
				@Override
				public int getOffsetDocTypeEnd() {return 2;}
				@Override
				public int getOffsetIssuingState() {return 2;}
				@Override
				public int getOffsetIssuingStateEnd() {return 5;}
				@Override
				public int getOffsetDocNo() {return 5;}
				@Override
				public int getOffsetDocNoEnd() {return s;}
				@Override
				public int getOffsetDocNoCd() {return s;}
				@Override
				public int getOffsetDocNoCdEnd() {return s+1;}
				@Override
				public int getOffsetOptionalData() {return 15;}
				@Override
				public int getOffsetOptionalDataEnd() {return 30;}

				//second line
				@Override
				public int getOffsetDoB() {return 30;}
				@Override
				public int getOffsetDoBEnd() {return 36;}
				@Override
				public int getOffsetDoBCd() {return 36;}
				@Override
				public int getOffsetDoBCdEnd() {return 37;}
				@Override
				public int getOffsetSex() {return 37;}
				@Override
				public int getOffsetSexEnd() {return 38;}
				@Override
				public int getOffsetDoE() {return 38;}
				@Override
				public int getOffsetDoEEnd() {return 44;}
				@Override
				public int getOffsetDoECd() {return 44;}
				@Override
				public int getOffsetDoECdEnd() {return 45;}
				@Override
				public int getOffsetNationality() {return 45;}
				@Override
				public int getOffsetNationalityEnd() {return 48;}
				@Override
				public int getOffsetOptionalData2() {return 48;}
				@Override
				public int getOffsetOptionalData2End() {return 59;}
				@Override
				public int getOffsetCompositeCd() {return 59;}
				@Override
				public int getOffsetCompositeCdEnd() {return 60;}		
				
				//third line
				@Override
				public int getOffsetName() {return 60;}
				@Override
				public int getOffsetNameEnd() {return 90;}

				//not present
				@Override
				public int getOffsetOptionalDataCd() {return 0;}
				@Override
				public int getOffsetOptionalDataCdEnd() {return 0;}

				@Override
				public String calculateCompositeCd(String mrz) {
					String compositeData = mrz.substring(getOffsetDocNo(), getOffsetOptionalDataEnd());
					compositeData += mrz.substring(getOffsetDoB(), getOffsetDoBCdEnd());
					compositeData += mrz.substring(getOffsetDoE(), getOffsetDoECdEnd());
					compositeData += mrz.substring(getOffsetOptionalData2(), getOffsetOptionalData2End());
					
					return new String(new byte[] {computeChecksum(compositeData.getBytes(), 0, compositeData.length())});
				}

				
			};
		}
		
		else {			
			return Mrz.td1;
		}
	}
}
