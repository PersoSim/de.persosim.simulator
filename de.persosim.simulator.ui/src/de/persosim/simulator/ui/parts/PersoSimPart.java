package de.persosim.simulator.ui.parts;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;

import org.eclipse.e4.ui.di.Focus;
import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.jface.viewers.ColumnWeightData;
import org.eclipse.jface.viewers.ILazyContentProvider;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.OwnerDrawLabelProvider;
import org.eclipse.jface.viewers.TableLayout;
import org.eclipse.jface.viewers.TableViewer;
import org.eclipse.jface.viewers.TableViewerColumn;
import org.eclipse.jface.window.DefaultToolTip;
import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.events.KeyAdapter;
import org.eclipse.swt.events.KeyEvent;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.ScrollBar;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;

import de.persosim.simulator.log.LinkedListLogListener;
import de.persosim.driver.connector.ui.dialogs.PersoSimFileDialog;
import de.persosim.driver.connector.ui.theme.ThemedMessageDialog;
import de.persosim.driver.connector.ui.theme.ThemeColors;
import de.persosim.simulator.log.PersoSimLogEntry;
import de.persosim.simulator.log.PersoSimLogFormatter;
import de.persosim.simulator.ui.handlers.SelectPersoFromFileHandler;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.inject.Inject;

public class PersoSimPart
{
	private static final String[] COLUMN_TITLES = { "Timestamp", "Log Level", "Log Tags", "Log Message" };
	private static final int[] COLUMN_WEIGHTS = { 15, 5, 10, 70 };
	private static final int[] COLUMN_MIN_WIDTHS = { 140, 60, 90, 300 };

	// Remember column width for column visibility toggle
	private final Map<TableColumn, Integer> columnWidths = new HashMap<>();
	private final UISynchronize sync;
	private TableViewer logTableViewer;
	private Table table;

	private Thread updateThread;

	private Font defaultFont;
	private Font boldFont;

	private boolean isLocked = false;
	private boolean wasDragging = false;
	private boolean isProgrammaticSelection = false;
	private int lastLogCount = 0;
	private boolean isMultiLineLogEnabled = false;

	private Composite loggingArea;
	private Composite tableArea;


	@Inject
	public PersoSimPart(UISynchronize sync)
	{
		this.sync = sync;
	}

	@PostConstruct
	public void createComposite(Composite loggingArea)
	{
		this.loggingArea = loggingArea;
		loggingArea.setLayout(new GridLayout(1, false));

		tableArea = new Composite(loggingArea, SWT.NONE);
		tableArea.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		tableArea.setLayout(new GridLayout(1, false));

		createTableViewerAndTable();
		// The log dialog builds this part itself and never calls @PreDestroy. Without this, every opening of
		// the log window would leave a refresh thread behind, polling a disposed table.
		loggingArea.addDisposeListener(e -> onDestroy());

		// createConsoleIn();
	}


	private void createTableViewerAndTable()
	{
		// Remove table if exists
		for (Control childControl : tableArea.getChildren()) {
			childControl.dispose();
		}

		// Restore initial values
		isLocked = false;
		wasDragging = false;
		isProgrammaticSelection = false;
		lastLogCount = 0;

		logTableViewer = new TableViewer(tableArea, SWT.BORDER | SWT.FULL_SELECTION | SWT.V_SCROLL | SWT.H_SCROLL | SWT.MULTI | SWT.VIRTUAL);
		table = logTableViewer.getTable();
		table.setHeaderVisible(true);
		table.setLinesVisible(true);
		// Out of the stylesheet, not out of whatever colour the surrounding composite happens to carry at
		// this moment: the log window is built before the theme reaches it.
		table.setBackground(ThemeColors.color(table.getDisplay(), ThemeColors.Key.PANEL));
		table.setHeaderBackground(ThemeColors.color(table.getDisplay(), ThemeColors.Key.TABLE_HEADER));
		table.setHeaderForeground(ThemeColors.color(table.getDisplay(), ThemeColors.Key.TEXT));
		table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

		createColumns();
		addResizeListenerForLastColumn();
		setLabelProvider();
		addVerticalBarListener();
		addContextMenu();
		addCtrlListener();
		addDynamicTooltip();
		changeSelectionColors();
		addFonts();
		addContentProvider();
		addEntrySelectionChangeListener();

		tableArea.layout(true, true);
		startUpdateThread();

		// Select first entry
		int itemCount = table.getItemCount();
		if (itemCount > 0) {
			table.setSelection(0);
			table.showSelection();
		}
	}

	private void addContentProvider()
	{
		// Use ILazyContentProvider for performance
		logTableViewer.setUseHashlookup(true);
		logTableViewer.setContentProvider(new ILazyContentProvider() {
			@Override
			public void updateElement(int index)
			{
				PersoSimLogEntry entry = de.persosim.simulator.ui.Activator.getListLogListener().getEntry(index);
				logTableViewer.replace(entry, index);
			}

			@Override
			public void dispose()
			{
				// nothing to do
			}

			@Override
			public void inputChanged(org.eclipse.jface.viewers.Viewer viewer, Object oldInput, Object newInput)
			{
				// nothing to do
			}
		});
	    LinkedListLogListener listener = de.persosim.simulator.ui.Activator.getListLogListener();
	    logTableViewer.setInput(listener);
	    logTableViewer.setItemCount(listener != null ? listener.getNumberOfCachedEntries() : 0);
	}

	private void addFonts()
	{
		Label label = new Label(table, SWT.NONE);
		if (defaultFont == null || defaultFont.isDisposed()) {
			defaultFont = ownFont(label.getFont(), PersoSimLogEntry.DEFAULT_FONT_STYLE);
			loggingArea.addDisposeListener(e -> defaultFont.dispose());
		}
		if (boldFont == null || boldFont.isDisposed()) {
			boldFont = ownFont(label.getFont(), SWT.BOLD);
			loggingArea.addDisposeListener(e -> boldFont.dispose());
		}
	}

	/**
	 * A font of this part's own in the given style, built from the base font's data.
	 * <p>
	 * {@code FontDescriptor.createFrom(font).setStyle(style).createFont(device)} may return the very font it
	 * was created from: JFace returns the original when the data did not change, which is the case for the
	 * default style {@code SWT.NORMAL}. Disposing that font when the log window closes would free the
	 * application's shared typeface. Every widget still using it would then hold a disposed font, and the
	 * CSS engine fails with "Graphic is disposed" on the next colour-scheme change.
	 *
	 * @param base  the font to take family and height from
	 * @param style the style the new font gets
	 * @return a new font, owned by this part
	 */
	private static Font ownFont(Font base, int style)
	{
		FontData[] fontData = base.getFontData();
		for (FontData data : fontData) {
			data.setStyle(style);
		}
		return new Font(base.getDevice(), fontData);
	}

	private void addEntrySelectionChangeListener()
	{
		// Selection listener (with programmatic flag)
		logTableViewer.addSelectionChangedListener(event -> {
			if (isProgrammaticSelection)
				return;
			IStructuredSelection selection = (IStructuredSelection) logTableViewer.getSelection();
			PersoSimLogEntry selectedEntry = (PersoSimLogEntry) selection.getFirstElement();
			boolean isVerticalScrollbarVisible = table.getVerticalBar().isVisible();
			if (isVerticalScrollbarVisible) {
				if (selectedEntry != null) {
					// Handle the selected log entry
					lockAutoScroll();
				}
				else {
					if (isVerticalBarAtBottom()) {
						unlockAutoScroll();
					}
					else {
						lockAutoScroll();
					}
				}
			}
		});

		table.addListener(SWT.MenuDetect, event -> {
			Point pt = table.toControl(event.x, event.y);
			TableItem selectedItem = table.getItem(pt);
			if (selectedItem != null && table.isSelected(table.indexOf(selectedItem))) {
				// Right-click on selected item
				boolean isVerticalScrollbarVisible = table.getVerticalBar().isVisible();
				if (!isVerticalScrollbarVisible) {
					unlockAutoScroll();
				}
			}
		});

	}


	private boolean isVerticalBarAtBottom()
	{
		boolean isVerticalScrollbarVisible = table.getVerticalBar().isVisible();
		if (!isVerticalScrollbarVisible)
			return false;
		int top = table.getTopIndex();
		int visible = table.getClientArea().height / table.getItemHeight();
		int last = table.getItemCount() - 1;
		return (top + visible) >= last;
	}

	private void addVerticalBarListener()
	{
		ScrollBar verticalBar = table.getVerticalBar();
		verticalBar.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e)
			{
				if (e.detail == SWT.DRAG) {
					wasDragging = true;
				}
				else if (e.detail == SWT.NONE && wasDragging) {
					wasDragging = false;
					if (isVerticalBarAtBottom()) {
						unlockAutoScroll();
					}
					else {
						lockAutoScroll();
					}
				}
			}
		});
	}

	private void lockAutoScroll()
	{
		if (!isLocked) {
			isLocked = true;
		}
	}

	private void unlockAutoScroll()
	{
		if (isLocked) {
			isLocked = false;
		}
	}

	/**
	 * The colour a log entry is written in. The entry only has an SWT system-colour id
	 * ({@code PersoSimLogEntry} is free of SWT), and those ids are chosen for a light background. On a dark
	 * one black text would be unreadable. The id therefore only selects which colour is meant. The value
	 * comes from the application's stylesheet ({@code ThemeColors.Key.LOG_*}), where every colour of the
	 * interface is defined.
	 *
	 * @param display the display the colour comes from
	 * @param colorId the entry's colour id
	 * @return the colour to write the entry in, never {@code null}
	 */
	private static Color logColor(Display display, int colorId)
	{
		ThemeColors.Key key;
		switch (colorId) {
		case SWT.COLOR_DARK_GREEN:
			key = ThemeColors.Key.LOG_INFO;
			break;
		case SWT.COLOR_DARK_YELLOW:
			key = ThemeColors.Key.LOG_WARN;
			break;
		case SWT.COLOR_RED:
			key = ThemeColors.Key.LOG_ERROR;
			break;
		default:
			key = ThemeColors.Key.LOG_DEFAULT;
			break;
		}
		return ThemeColors.color(display, key);
	}

	private void addDynamicTooltip()
	{
		DefaultToolTip toolTip = new DefaultToolTip(table, org.eclipse.jface.window.ToolTip.RECREATE, false);
		toolTip.setShift(new Point(10, 10));
		toolTip.setHideOnMouseDown(false);
		// The tooltip sits on the panel colour like everything else, and its text follows the entry's level.
		toolTip.setBackgroundColor(ThemeColors.color(table.getDisplay(), ThemeColors.Key.PANEL));
		table.setToolTipText("");
		int delayDefault = 300;
		int delayMax = Integer.MAX_VALUE;
		toolTip.setPopupDelay(delayDefault);
		table.addListener(SWT.MouseMove, event -> {
			TableItem item = table.getItem(new Point(event.x, event.y));
			if (item != null) {
				int x = event.x;
				int col = -1;
				int cumWidth = 0;
				for (int i = 0; i < table.getColumnCount(); i++) {
					cumWidth += table.getColumn(i).getWidth();
					if (x < cumWidth) {
						col = i;
						break;
					}
				}
				if (col >= 0) {
					Object data = item.getData();
					if (data instanceof PersoSimLogEntry entry) {
						String text = switch (col) {
							case 0 -> entry.getTimeStamp();
							case 1 -> entry.getLogLevel().name();
							case 2 -> PersoSimLogFormatter.getFormattedLogTags(entry, PersoSimLogFormatter.NO_TAGS_AVAILABLE_INFO);
							case 3 -> entry.getLogContent();
							default -> "";
						};
						toolTip.setText(text);
						toolTip.setForegroundColor(logColor(table.getDisplay(), entry.getColorId()));
						toolTip.setPopupDelay(delayDefault);
						if (entry.getFontStyle() == SWT.BOLD)
							toolTip.setFont(boldFont);
						else
							toolTip.setFont(defaultFont);
						return;
					}
				}
			}
			toolTip.setText("");
			toolTip.setPopupDelay(delayMax); // hide() does not work properly
		});

		table.addListener(SWT.MouseExit, event -> {
			toolTip.setText("");
			toolTip.setPopupDelay(delayMax);
		});
	}

	private void changeSelectionColors()
	{
		Display display = table.getDisplay();
		// Looked up inside the listener below, not here: a colour scheme change hands out new colours, and a
		// captured one would be the old scheme's (and, if it were disposed, SWT would throw while painting).

		table.addListener(SWT.EraseItem, event -> {
			TableItem item = (TableItem) event.item;
			boolean isSelected = false;
			for (TableItem selected : table.getSelection()) {
				if (selected == item) {
					isSelected = true;
					break;
				}
			}
			if (isSelected) {
				// A tint the coloured log texts stay readable on (the accent blue made a green INFO entry
				// nearly invisible), and a line above and below the row in the accent colour to mark it as
				// selected. Both come from the stylesheet (Label.logSelection/.logSelectionBorder).
				Rectangle bounds = event.getBounds();
				event.gc.setBackground(ThemeColors.color(display, ThemeColors.Key.LOG_SELECTION));
				event.gc.fillRectangle(bounds);
				event.gc.setForeground(ThemeColors.color(display, ThemeColors.Key.LOG_SELECTION_BORDER));
				event.gc.drawLine(bounds.x, bounds.y, bounds.x + bounds.width - 1, bounds.y);
				int bottom = bounds.y + bounds.height - 1;
				event.gc.drawLine(bounds.x, bottom, bounds.x + bounds.width - 1, bottom);
				event.detail &= ~SWT.SELECTED;
			} else {
				// The rows are painted by us as well (the entries are owner-drawn, and a multi-line row is
				// taller than the platform's own background fill). Without this a row keeps the light
				// background the platform gives it, and the log window's rows stay light in the dark scheme.
				event.gc.setBackground(ThemeColors.color(display, ThemeColors.Key.PANEL));
				event.gc.fillRectangle(event.getBounds());
				event.detail &= ~SWT.BACKGROUND;
			}
		});
	}

	private void createColumns()
	{
		TableLayout tableLayout = new TableLayout();
		table.setLayout(tableLayout);

		for (int i = 0; i < COLUMN_TITLES.length; i++) {
			tableLayout.addColumnData(new ColumnWeightData(COLUMN_WEIGHTS[i], COLUMN_MIN_WIDTHS[i], true));
			createTableViewerColumn(COLUMN_TITLES[i], SWT.LEFT);
		}
	}

	private TableViewerColumn createTableViewerColumn(String title, int alignment)
	{
		TableViewerColumn viewerColumn = new TableViewerColumn(logTableViewer, alignment);
		TableColumn column = viewerColumn.getColumn();
		column.setText(title);
		column.setResizable(true);
		column.setMoveable(true);
		return viewerColumn;
	}

	private void addResizeListenerForLastColumn()
	{
		table.addListener(SWT.Resize, event -> {
			TableColumn[] columns = table.getColumns();
			if (columns.length == 0)
				return;

			int totalWidth = table.getClientArea().width;
			int fixedWidth = 0;
			for (int i = 0; i < columns.length - 1; i++) {
				fixedWidth += columns[i].getWidth();
			}
			int lastColWidth = Math.max(100, totalWidth - fixedWidth);
			columns[columns.length - 1].setWidth(lastColWidth);
		});
	}

	private static final int MIN_ROW_HEIGHT = 20; // Minimal cell height in table

	private void setLabelProvider()
	{
		Display display = table.getDisplay();
		logTableViewer.setLabelProvider(new OwnerDrawLabelProvider() {
			@Override
			protected void measure(Event event, Object element)
			{
				if (isMultiLineLogEnabled) {
					PersoSimLogEntry entry = (PersoSimLogEntry) element;
					int column = event.index;
					int height = MIN_ROW_HEIGHT;
					if (column == 3) { // MultiLine only for column with log content
						String colContent = entry.getLogContent();
						String[] lines = colContent.split("\\R");
						int totalHeight = 0;
						for (String line : lines) {
							Point extent = event.gc.textExtent(line);
							totalHeight += extent.y;
						}

						// Add padding and set row height
						int padding = 4;
						height = Math.max(totalHeight + padding, MIN_ROW_HEIGHT);
					}
					event.height = Math.max(event.height, height);
				}
				else
					event.height = MIN_ROW_HEIGHT;
			}

			@Override
			protected void paint(Event event, Object element)
			{
				PersoSimLogEntry entry = (PersoSimLogEntry) element;
				event.gc.setForeground(logColor(display, entry.getColorId()));
				if (entry.getFontStyle() == SWT.BOLD) {
					event.gc.setFont(boldFont);
				}
				else {
					event.gc.setFont(defaultFont);
				}

				int column = event.index;
				String colContent = "";
				switch (column) {
					case 0:
						colContent = entry.getTimeStamp();
						break;
					case 1:
						colContent = entry.getLogLevel().name();
						break;
					case 2:
						colContent = PersoSimLogFormatter.getFormattedLogTags(entry, null);
						break;
					case 3:
						colContent = entry.getLogContent();
						break;
					default:
						// not possible; internal error
						break;
				}

				if (!isMultiLineLogEnabled && column == 3) {
					String[] colContentParts = colContent.split("\\R");
					int noParts = colContentParts.length;
					if (noParts > 1) {
						StringBuilder colContentSingleLine = new StringBuilder();
						for (int i = 0; i < noParts; i++) {
							String part = colContentParts[i];
							colContentSingleLine.append(part);
							if (i < colContentParts.length - 1)
								colContentSingleLine.append(" | ");
						}
						colContent = colContentSingleLine.toString();
					}
					event.gc.drawText(colContent, event.x + 3, event.y + 3, true);
				}
				else if (isMultiLineLogEnabled && column == 3) {
					String[] lines = colContent.split("\\R");
					int x = event.x + 3;
					int y = event.y + 3;
					for (String line : lines) {
						event.gc.drawText(line, x, y, true);
						y += event.gc.textExtent(line).y;
					}
				}
				else {
					event.gc.drawText(colContent, event.x + 3, event.y + 3, true);
				}
			}
		});
	}

	private void addContextMenu()
	{
		Menu contextMenu = new Menu(table);
		table.setMenu(contextMenu);

		addContextMenuCopy(contextMenu);
		new MenuItem(contextMenu, SWT.SEPARATOR);
		addContextMenuLogLevel(contextMenu);
		addContextMenuLoadPersonalization(contextMenu);
		addContextMenuSaveLogToFile(contextMenu);
		new MenuItem(contextMenu, SWT.SEPARATOR);
		addContextMenuLogMultiLineLog(contextMenu);

		MenuItem submenuItem = new MenuItem(contextMenu, SWT.CASCADE);
		submenuItem.setText("Columns visibility");
		Menu submenu = new Menu(contextMenu);
		submenuItem.setMenu(submenu);

		for (TableColumn tableColumn : table.getColumns()) {
			createColumnVisibilityItem(submenu, tableColumn);
		}
	}

	private void addContextMenuCopy(Menu contextMenu)
	{
		MenuItem copyItem = new MenuItem(contextMenu, SWT.CASCADE);
		copyItem.setText("&Copy selected entries");
		copyItem.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e)
			{
				copySelectedRowsToClipboard();
			}
		});
	}

	public void copySelectedRowsToClipboard()
	{
		IStructuredSelection selection = (IStructuredSelection) logTableViewer.getSelection();
		if (!selection.isEmpty()) {
			StringBuilder selectedText = new StringBuilder();
			for (Object obj : selection.toArray()) {
				selectedText.append(PersoSimLogFormatter.format((PersoSimLogEntry) obj)).append('\n');
			}
			Clipboard clipboard = new Clipboard(table.getDisplay());
			TextTransfer textTransfer = TextTransfer.getInstance();
			clipboard.setContents(new Object[] { selectedText.toString() }, new Transfer[] { textTransfer });
			clipboard.dispose();
		}
	}

	public void addCtrlListener()
	{
		table.addKeyListener(new KeyAdapter() {
			@Override
			public void keyPressed(KeyEvent e)
			{
				if ((e.stateMask & SWT.CTRL) != 0 && (e.keyCode == 'c' || e.keyCode == 'C')) {
					copySelectedRowsToClipboard();
				}
				else if ((e.stateMask & SWT.CTRL) != 0 && (e.keyCode == 'a' || e.keyCode == 'A')) {
					table.selectAll();
				}
			}
		});
	}

	private void addContextMenuLogLevel(Menu contextMenu)
	{
		MenuItem changeLogLevelItem = new MenuItem(contextMenu, SWT.CASCADE);
		changeLogLevelItem.setText("Configure Log Levels && Tags");
		changeLogLevelItem.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e)
			{
				new LogLevelDialog(table.getShell()).open();
			}
		});
	}

	private void addContextMenuLoadPersonalization(Menu contextMenu)
	{
		MenuItem selectPersonalization = new MenuItem(contextMenu, SWT.CASCADE);
		selectPersonalization.setText("Load Profile from file");
		selectPersonalization.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e)
			{
				new SelectPersoFromFileHandler().execute(table.getShell());
			}
		});
	}


	private void addContextMenuSaveLogToFile(Menu contextMenu)
	{
		MenuItem saveLogItem = new MenuItem(contextMenu, SWT.CASCADE);
		saveLogItem.setText("Save log to file");
		saveLogItem.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e)
			{
				saveLogToFile();
			}
		});
	}


	/**
	 * Asks where the log should go and writes it there.
	 * <p>
	 * Uses the application's own file chooser, like every other load/save of PersoSim. It proposes the name
	 * {@code PersoSim_<timestamp>.log}, starts in the directory of the last log that was written
	 * ({@link PersoSimFileDialog#MEMORY_LOG}) and, until there is one, in the working directory.
	 */
	private void saveLogToFile()
	{
		String logFileName = "PersoSim_" + new SimpleDateFormat("yyyyMMddHHmmss").format(Calendar.getInstance().getTime()) + ".log";

		PersoSimFileDialog fileDialog = new PersoSimFileDialog(table.getShell(), SWT.SAVE);
		fileDialog.setText("Save log to file");
		fileDialog.setPathMemory(PersoSimFileDialog.MEMORY_LOG);
		fileDialog.setDefaultPath(new File("").getAbsolutePath());
		fileDialog.setFilterExtensions(PersoSimFileDialog.LOG_FILTER_EXTENSIONS);
		fileDialog.setFilterNames(PersoSimFileDialog.LOG_FILTER_NAMES);
		fileDialog.setFileName(logFileName);
		fileDialog.setOverwrite(true);

		String target = fileDialog.openDlg();
		if (target == null || target.trim().isEmpty()) {
			return;
		}

		File file = new File(target.trim());
		try {
			LinkedListLogListener listener = de.persosim.simulator.ui.Activator.getListLogListener();
			int count = listener.getNumberOfCachedEntries();
			try (PrintWriter writer = new PrintWriter(new BufferedWriter(new FileWriter(file)))) {
				for (int i = 0; i < count; i++) {
					writer.write(PersoSimLogFormatter.format(listener.getEntry(i)));
					writer.write('\n');
				}
			}
			ThemedMessageDialog.openInformation(table.getShell(), "Info", "Logfile written to " + file.getAbsolutePath());
		}
		catch (IOException ioe) {
			BasicLogger.logException(getClass(), ioe);
			ThemedMessageDialog.openError(table.getShell(), "Writing failed",
					"The log could not be written to " + file.getAbsolutePath() + ":\n" + ioe.getMessage());
		}
	}

	private void addContextMenuLogMultiLineLog(Menu contextMenu)
	{
		MenuItem menuItem = new MenuItem(contextMenu, SWT.CHECK);
		menuItem.setText("MultiLine log");
		menuItem.setSelection(isMultiLineLogEnabled);
		menuItem.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e)
			{
				isMultiLineLogEnabled = menuItem.getSelection();
				createTableViewerAndTable();
			}
		});
	}

	private void createColumnVisibilityItem(Menu parent, final TableColumn column)
	{
		final MenuItem menuItem = new MenuItem(parent, SWT.CHECK);
		menuItem.setText(column.getText());
		menuItem.setSelection(column.getWidth() > 0);
		menuItem.setSelection(true);
		menuItem.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e)
			{
				if (menuItem.getSelection()) {
					int width = columnWidths.getOrDefault(column, 150);
					column.setWidth(width);
					column.setResizable(true);
				}
				else {
					columnWidths.put(column, column.getWidth());
					column.setWidth(0);
					column.setResizable(false);
				}
			}
		});
	}

	/**
	 * Shows the entries logged since the last look. The auto-scroll lock (set when the user selects an entry or
	 * drags the scroll bar away from the end) only stops the scrolling. New entries are shown either way, so the log
	 * keeps updating while the user reads further up.
	 */
	private void refreshLogTable() {
		if (table == null || table.isDisposed() || logTableViewer == null || logTableViewer.getControl() == null
				|| logTableViewer.getControl().isDisposed()) {
			return;
		}

		LinkedListLogListener listener = de.persosim.simulator.ui.Activator.getListLogListener();
		if (listener == null) {
			return;
		}

		int count = listener.getNumberOfCachedEntries();
		if (count == 0) {
			return;
		}

		if (count != lastLogCount) {
			logTableViewer.setItemCount(count);
			lastLogCount = count;
		}

		logTableViewer.refresh(false); // Only refresh visible rows

		if (!isLocked && !table.isDisposed() && table.getVerticalBar() != null && table.getVerticalBar().isVisible()) {
			scrollToEnd();
		}
	}

	private void scrollToEnd()
	{
		int itemCount = table.getItemCount();
		if (itemCount > 0) {
			isProgrammaticSelection = true;
			table.setSelection(itemCount - 1);
			table.showSelection();
			isProgrammaticSelection = false;
		}
	}

	/**
	 * Update Thread for refreshing log view
	 */
	private void startUpdateThread() {
		if (updateThread != null) {
			return;
		}
		updateThread = new Thread(() -> {
			while (!Thread.currentThread().isInterrupted()) {
				if (sync != null) {
					try {
						sync.syncExec(() -> {
							if (table != null && !table.isDisposed()) {
								refreshLogTable();
							}
						});
					} catch (SWTException e) {
						if (e.code == SWT.ERROR_DEVICE_DISPOSED || e.code == SWT.ERROR_WIDGET_DISPOSED) {
							// The display or the window is gone: the application is shutting down.
							break;
						}
						BasicLogger.logException(getClass(), e, LogLevel.DEBUG);
					} catch (RuntimeException e) {
						// One failed refresh must not end the refreshing for the rest of the session. Otherwise the log
						// window shows nothing new until it is opened again.
						BasicLogger.logException(getClass(), e, LogLevel.DEBUG);
					}
				}

				try {
					Thread.sleep(500);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					break;
				}
			}
		}, "PersoSimLogRefreshThread");
		updateThread.setDaemon(true);
		updateThread.start();
	}

	@PreDestroy
	public void onDestroy()
	{
		if (updateThread != null && updateThread.isAlive()) {
			updateThread.interrupt();
		}
	}

	@Focus
	public void setFocus()
	{
		logTableViewer.getControl().setFocus();
	}
}
