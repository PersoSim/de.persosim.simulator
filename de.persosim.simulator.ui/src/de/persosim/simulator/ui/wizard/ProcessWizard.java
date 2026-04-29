package de.persosim.simulator.ui.wizard;

import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StackLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

public class ProcessWizard {

    private final Composite parent;
    private final Composite[] pages;

    private final String[] selectionTitles = {
        "Profile Selection",
        "Technology Selection",
        "Simulation"
    };

    private final String[] nodeTexts = {
        "Profile",
        "Technology",
        "Simulation"
    };

    private int currentIndex = 0;

    private final Composite pageContainer;
    private final StackLayout stackLayout;
    private final Label selectionLabel;

    private final Composite flowDiagramComposite;
    private final Label[] flowLabels = new Label[3];

    private final Composite wizardBar;
    private final Button btnBack;
    private final Button btnLogging;
    private final Button btnStartSimulation;
    private final Button btnNext;

    private Canvas flowCanvas;

    private static final int RADIUS_NORMAL = 8;
    private static final int RADIUS_ACTIVE = 12;
    private static final int LINE_Y = 15;

    private final UISynchronize sync;

    public ProcessWizard(Composite parent, UISynchronize sync) {
        this.parent = parent;
        this.sync = sync;
        parent.setLayout(new GridLayout(1, false));

        Composite headerComposite = new Composite(parent, SWT.NONE);
        headerComposite.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        GridLayout headerLayout = new GridLayout(1, false);
        headerLayout.marginWidth = 20;
        headerLayout.marginHeight = 15;
        headerLayout.verticalSpacing = 10;
        headerComposite.setLayout(headerLayout);

        selectionLabel = new Label(headerComposite, SWT.NONE);
        selectionLabel.setText(selectionTitles[currentIndex]);
        selectionLabel.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, true, false));
        selectionLabel.setData("org.eclipse.e4.ui.css.CssClassName", "headerSite");

        pageContainer = new Composite(parent, SWT.NONE);
        pageContainer.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        stackLayout = new StackLayout();
        pageContainer.setLayout(stackLayout);

        pages = new Composite[] {
            new ProfileSelection(pageContainer, SWT.NONE, this),
            new TechnologySelection(pageContainer, SWT.NONE, this),
            new Simulation(pageContainer, SWT.NONE, sync, this)
        };

        currentIndex = 0;
        stackLayout.topControl = pages[currentIndex];
        pageContainer.layout(true, true);

        wizardBar = new Composite(parent, SWT.NONE);
        wizardBar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        GridLayout barLayout = new GridLayout(4, false);
        barLayout.marginWidth = 10;
        barLayout.marginHeight = 8;
        barLayout.horizontalSpacing = 10;
        wizardBar.setLayout(barLayout);

        btnBack = new Button(wizardBar, SWT.PUSH);
        btnBack.setText("Back");
        btnBack.setLayoutData(new GridData(SWT.BEGINNING, SWT.CENTER, false, false));

        Composite spacer = new Composite(wizardBar, SWT.NONE);
        GridData spacerData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        spacerData.minimumWidth = 30;
        spacer.setLayoutData(spacerData);

        Composite rightGroup = new Composite(wizardBar, SWT.NONE);
        rightGroup.setLayoutData(new GridData(SWT.END, SWT.CENTER, false, false));
        GridLayout rightGroupLayout = new GridLayout(2, false);
        rightGroupLayout.horizontalSpacing = 10;
        rightGroupLayout.marginWidth = 0;
        rightGroup.setLayout(rightGroupLayout);

        btnLogging = new Button(rightGroup, SWT.PUSH);
        btnLogging.setText("Logging");

        btnStartSimulation = new Button(rightGroup, SWT.PUSH);
        btnStartSimulation.setText("Start Simulation");

        btnNext = new Button(wizardBar, SWT.PUSH);
        btnNext.setText("Next");
        btnNext.setLayoutData(new GridData(SWT.END, SWT.CENTER, false, false));

        updateBackNextVisibility();

        flowDiagramComposite = new Composite(parent, SWT.NONE);
        flowDiagramComposite.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        GridLayout flowLayout = new GridLayout(1, false);
        flowLayout.marginWidth = 0;
        flowLayout.marginHeight = 0;
        flowLayout.verticalSpacing = 0;
        flowDiagramComposite.setLayout(flowLayout);

        Composite flowPanel = new Composite(flowDiagramComposite, SWT.NONE);
        flowPanel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        flowPanel.setBackground(parent.getDisplay().getSystemColor(SWT.COLOR_WIDGET_LIGHT_SHADOW));

        GridLayout flowPanelLayout = new GridLayout(1, false);
        flowPanelLayout.marginWidth = 0;
        flowPanelLayout.marginHeight = 8;
        flowPanelLayout.verticalSpacing = 0;
        flowPanel.setLayout(flowPanelLayout);

        flowCanvas = new Canvas(flowPanel, SWT.NONE);
        GridData canvasData = new GridData(SWT.FILL, SWT.TOP, true, false);
        canvasData.heightHint = 32;
        flowCanvas.setLayoutData(canvasData);
        flowCanvas.setBackground(flowPanel.getBackground());

        Composite labelsRow = new Composite(flowPanel, SWT.NONE);
        labelsRow.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        labelsRow.setBackground(flowPanel.getBackground());

        GridLayout labelsLayout = new GridLayout(3, true);
        labelsLayout.marginWidth = 0;
        labelsLayout.marginHeight = 0;
        labelsLayout.horizontalSpacing = 0;
        labelsRow.setLayout(labelsLayout);

        for (int i = 0; i < 3; i++) {
            Composite col = new Composite(labelsRow, SWT.NONE);
            col.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
            col.setBackground(flowPanel.getBackground());
            col.setLayout(new GridLayout(1, false));

            Label lbl = new Label(col, SWT.CENTER);
            lbl.setText(nodeTexts[i]);
            lbl.setLayoutData(new GridData(SWT.CENTER, SWT.TOP, true, false));
            lbl.setBackground(flowPanel.getBackground());
            flowLabels[i] = lbl;
        }

        flowCanvas.addPaintListener(e -> {
            int width = flowCanvas.getClientArea().width;
            int x1 = width / 8;
            int x2 = width / 2;
            int x3 = width * 7 / 8;
            int[] xs = { x1, x2, x3 };

            e.gc.setAntialias(SWT.ON);
            e.gc.setBackground(flowCanvas.getDisplay().getSystemColor(SWT.COLOR_BLACK));
            e.gc.setForeground(flowCanvas.getDisplay().getSystemColor(SWT.COLOR_BLACK));
            e.gc.setLineWidth(2);
            e.gc.drawLine(x1, LINE_Y, x3, LINE_Y);

            for (int i = 0; i < 3; i++) {
                int r = (i == currentIndex) ? RADIUS_ACTIVE : RADIUS_NORMAL;
                e.gc.fillOval(xs[i] - r, LINE_Y - r, 2 * r, 2 * r);
            }
        });

        btnBack.addListener(SWT.Selection, e -> back());
        btnNext.addListener(SWT.Selection, e -> next());

        btnLogging.addListener(SWT.Selection, e -> {
            System.out.println("Logging button clicked");
        });

        btnStartSimulation.addListener(SWT.Selection, e -> {
            if ("Start Simulation".equals(btnStartSimulation.getText())) {
                setStartSimulationText("Stop Simulation");
            } else {
                setStartSimulationText("Start Simulation");
            }
        });

        parent.layout(true, true);
    }

    private void switchPage(int index) {
        if (index < 0 || index >= pages.length) {
            return;
        }

        currentIndex = index;
        stackLayout.topControl = pages[index];
        selectionLabel.setText(selectionTitles[index]);
        parent.layout(true, true);
        pageContainer.layout(true, true);
        updateBackNextVisibility();

        if (flowCanvas != null && !flowCanvas.isDisposed()) {
            flowCanvas.redraw();
        }
    }

    public void next() {
        if (currentIndex < pages.length - 1) {
            switchPage(currentIndex + 1);
        }
    }

    public void back() {
        if (currentIndex > 0) {
            switchPage(currentIndex - 1);
        }
    }

    private void updateBackNextVisibility() {
        btnBack.setVisible(currentIndex > 0);
        btnNext.setVisible(currentIndex < pages.length - 1);
        wizardBar.layout(true, true);
    }

    public void setProfileSelection(String name) {
        flowLabels[0].setText(name);
        flowLabels[0].getParent().layout(true, true);
        flowDiagramComposite.layout(true, true);
    }

    public void setTechnologySelection(String name) {
        flowLabels[1].setText(name);
        flowLabels[1].getParent().layout(true, true);
        flowDiagramComposite.layout(true, true);
    }

    public void setSimulation(String status) {
        flowLabels[2].setText(status);
        flowLabels[2].getParent().layout(true, true);
        flowDiagramComposite.layout(true, true);
    }

    public void setStartSimulationText(String text) {
        btnStartSimulation.setText(text);
        wizardBar.layout(true, true);
    }
}