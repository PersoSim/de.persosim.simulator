package de.persosim.simulator.ui.wizard;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;

public class TechnologySelection extends Composite {

	private Composite leftComposite;
	private Composite rightPanel;
	private Composite virtualOptionsComposite;
	private Composite remoteOptionsComposite;

	private Button virtualPCSCDriver;
	private Button remoteIFD;
	private Button vSmartcard;
	private Button clVerifyA;

	private final ProcessWizard wizard;

	public TechnologySelection(Composite parent, int style, ProcessWizard wizard) {
		super(parent, style);
		this.wizard = wizard;
		this.setLayout(new GridLayout(1, false));

		Composite topComposite = new Composite(this, SWT.NONE);
		topComposite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

		GridLayout topLayout = new GridLayout(2, false);
		topLayout.horizontalSpacing = 100;
		topLayout.marginWidth = 20;
		topLayout.marginHeight = 20;
		topComposite.setLayout(topLayout);

		createLeftPanel(topComposite);
		createRightPanel(topComposite);

		SelectionAdapter mainSelectionListener = new SelectionAdapter() {
		    @Override
		    public void widgetSelected(SelectionEvent e) {
		        updateSubOptions();
		        updateRightPanel();
		        updateWizardTechnology();
		    }
		};
		
		virtualPCSCDriver.addSelectionListener(mainSelectionListener);
		remoteIFD.addSelectionListener(mainSelectionListener);
		vSmartcard.addSelectionListener(mainSelectionListener);
		clVerifyA.addSelectionListener(mainSelectionListener);
		
		for (Control c : virtualOptionsComposite.getChildren()) {
		    if (c instanceof Button b) {
		        b.addSelectionListener(mainSelectionListener);
		    }
		}

		for (Control c : remoteOptionsComposite.getChildren()) {
		    if (c instanceof Button b) {
		        b.addSelectionListener(mainSelectionListener);
		    }
		}

		updateSubOptions();
		updateRightPanel();
	}

	private void createLeftPanel(Composite parent) {
		leftComposite = new Composite(parent, SWT.BORDER);
		GridData leftData = new GridData(SWT.BEGINNING, SWT.TOP, false, false);
		leftData.widthHint = 220;
		leftData.heightHint = 330;
		leftComposite.setLayoutData(leftData);
		leftComposite.setData("org.eclipse.e4.ui.css.CssClassName", "leftPanel");

		GridLayout leftLayout = new GridLayout(1, false);
		leftLayout.verticalSpacing = 10;
		leftLayout.marginWidth = 15;
		leftLayout.marginHeight = 15;
		leftComposite.setLayout(leftLayout);

		virtualPCSCDriver = new Button(leftComposite, SWT.RADIO);
		virtualPCSCDriver.setText("Virtual PCSC Driver");
		virtualPCSCDriver.setSelection(true);

		virtualOptionsComposite = new Composite(leftComposite, SWT.NONE);
		GridData virtualData = new GridData(SWT.BEGINNING, SWT.TOP, false, false);
		virtualOptionsComposite.setLayoutData(virtualData);

		GridLayout virtualLayout = new GridLayout(1, false);
		virtualLayout.marginWidth = 20;
		virtualLayout.marginHeight = 0;
		virtualLayout.verticalSpacing = 6;
		virtualOptionsComposite.setLayout(virtualLayout);

		Button basicReaderVirtual = new Button(virtualOptionsComposite, SWT.RADIO);
		basicReaderVirtual.setText("Basic Reader");
		basicReaderVirtual.setSelection(true);

		Button standardReaderVirtual = new Button(virtualOptionsComposite, SWT.RADIO);
		standardReaderVirtual.setText("Standard Reader");

		remoteIFD = new Button(leftComposite, SWT.RADIO);
		remoteIFD.setText("Remote IFD");

		remoteOptionsComposite = new Composite(leftComposite, SWT.NONE);
		GridData remoteData = new GridData(SWT.BEGINNING, SWT.TOP, false, false);
		remoteOptionsComposite.setLayoutData(remoteData);

		GridLayout remoteLayout = new GridLayout(1, false);
		remoteLayout.marginWidth = 20;
		remoteLayout.marginHeight = 0;
		remoteLayout.verticalSpacing = 6;
		remoteOptionsComposite.setLayout(remoteLayout);

		Button basicReaderRemote = new Button(remoteOptionsComposite, SWT.RADIO);
		basicReaderRemote.setText("Basic Reader");
		basicReaderRemote.setSelection(true);

		Button standardReaderRemote = new Button(remoteOptionsComposite, SWT.RADIO);
		standardReaderRemote.setText("Standard Reader");

		vSmartcard = new Button(leftComposite, SWT.RADIO);
		vSmartcard.setText("VSmartcard");

		clVerifyA = new Button(leftComposite, SWT.RADIO);
		clVerifyA.setText("CL Verify A");
	}

	private void createRightPanel(Composite parent) {
		rightPanel = new Composite(parent, SWT.BORDER);
		GridData rightData = new GridData(SWT.FILL, SWT.TOP, true, false);
		rightData.widthHint = 350;
		rightData.heightHint = 330;
		rightPanel.setLayoutData(rightData);
		rightPanel.setData("org.eclipse.e4.ui.css.CssClassName", "rightPanel");

		GridLayout rightLayout = new GridLayout(1, false);
		rightLayout.marginWidth = 15;
		rightLayout.marginHeight = 15;
		rightPanel.setLayout(rightLayout);
	}

	private void updateSubOptions() {
		boolean showVirtual = virtualPCSCDriver.getSelection();
		boolean showRemote = remoteIFD.getSelection();

		GridData virtualData = (GridData) virtualOptionsComposite.getLayoutData();
		virtualData.exclude = !showVirtual;
		virtualOptionsComposite.setVisible(showVirtual);

		GridData remoteData = (GridData) remoteOptionsComposite.getLayoutData();
		remoteData.exclude = !showRemote;
		remoteOptionsComposite.setVisible(showRemote);

		leftComposite.layout(true, true);
		this.layout(true, true);
	}

	private void updateRightPanel() {
		for (Control child : rightPanel.getChildren()) {
			child.dispose();
		}

		if (remoteIFD.getSelection()) {
			Label title = new Label(rightPanel, SWT.NONE);
			title.setText("Configure Remote IFD");

		} else if (vSmartcard.getSelection()) {
			Label title = new Label(rightPanel, SWT.NONE);
			title.setText("Configure VSmartcard");

		} else if (clVerifyA.getSelection()) {
			Label title = new Label(rightPanel, SWT.NONE);
			title.setText("Configure CL Verify A");

		} 

		rightPanel.layout(true, true);
		this.layout(true, true);
	}
	
	private void updateWizardTechnology() {
	    String tech = "";
	    if (virtualPCSCDriver.getSelection()) {

	        for (Control c : virtualOptionsComposite.getChildren()) {
	            if (c instanceof Button b && b.getSelection()) {
	                tech = b.getText();
	                break;
	            }
	        }
	        tech = "Virtual PCSC Driver - " + tech;
	    } else if (remoteIFD.getSelection()) {
	        for (Control c : remoteOptionsComposite.getChildren()) {
	            if (c instanceof Button b && b.getSelection()) {
	                tech = b.getText();
	                break;
	            }
	        }
	        tech = "Remote IFD - " + tech;
	    } else if (vSmartcard.getSelection()) {
	        tech = "VSmartcard";
	    } else if (clVerifyA.getSelection()) {
	        tech = "CL Verify A";
	    }

	    wizard.setTechnologySelection(tech);
	}
}