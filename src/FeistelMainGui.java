import java.util.Base64;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Paths;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

import java.awt.Color;
import java.awt.ComponentOrientation;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;

/**
 * The main class that runs and handles the Feistel algorithm class.
 *
 * Happy cow says: "Muuuuuuu.."
 *
 * @author Ben Sabah.
 */
public class FeistelMainGui extends JFrame {
	private static final long serialVersionUID = -5259343195128817704L;

	// Layout constants for pixel-accurate alignment and resizing.
	private static final int PAD = 10;
	private static final int GAP = 8;
	private static final int SWITCHER_HEIGHT = 28;
	private static final int ROW_HEIGHT = 28;
	private static final int FILE_LABEL_WIDTH = 140;
	private static final int LIVE_LABEL_WIDTH = 92;
	private static final Dimension WINDOW_SIZE = new Dimension(450, 300);

	private final Random rnd = new Random();
	private final GuiUtils.ClipboardHandler clipboard = new GuiUtils.ClipboardHandler();
	private final JPanel panel;

	// Background single-thread executor for off-EDT live encryption.
	private final ExecutorService liveExecutor = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "feistel-live-crypto");
		t.setDaemon(true);
		return t;
	});
	private final AtomicLong liveSequence = new AtomicLong();

	// File mode (viewA) components.
	private JButton plainTextButton;
	private JButton cipherTextButton;
	private JButton keyButton;
	private JButton encryptButton;
	private JButton decryptButton;
	private JButton verifyButton;
	private JTextField plainTextField;
	private JTextField cipherTextField;
	private JTextField keyField;

	// Text/LIVE mode (viewB) components.
	private JButton otfPlainTextButton;
	private JButton otfCipherTextButton;
	private JButton otfKeyButton;
	private JTextArea otfPlainText;
	private JTextField otfCipherText;
	private JTextField otfKeyText;
	private JScrollPane otfPlainTextFrame;

	// View switching state.
	private boolean isViewA = false;
	private JButton viewSwitcherButton;
	private final List<JComponent> viewA = new LinkedList<>();
	private final List<JComponent> viewB = new LinkedList<>();

	public static void main(String[] args) {
		String plainPath = "p.txt";
		String cipherPath = "c.txt";
		String keyPath = "k.txt";

		if (args.length == 4) {
			automaticRunner(args[0], args[1], args[2], args[3]);
			return;
		}
		if (args.length == 3) {
			plainPath = args[0];
			cipherPath = args[1];
			keyPath = args[2];
		}

		final String p = plainPath;
		final String c = cipherPath;
		final String k = keyPath;
		SwingUtilities.invokeLater(() -> new FeistelMainGui(p, c, k));
	}

	private static void automaticRunner(String textPath, String cipherPath, String keyPath, String configPath) {
		try {
			byte[] key = Feistel.loadKey(keyPath);
			List<String> lines = Files.readAllLines(Paths.get(configPath), StandardCharsets.UTF_8);
			if (lines.isEmpty()) {
				GuiUtils.PopUpMessages.errorMsg("Your file(s) are empty");
				return;
			}
			String config = lines.get(0).trim().toLowerCase();

			switch (config) {
			case "encrypt":
				Feistel.encryptFile(textPath, cipherPath, key);
				GuiUtils.PopUpMessages.encMsg(true);
				break;
			case "decrypt":
				Feistel.decryptFile(cipherPath, textPath, key);
				GuiUtils.PopUpMessages.decMsg(true);
				break;
			case "verify":
				GuiUtils.PopUpMessages.verifyMsg(Feistel.verify(textPath, cipherPath, key));
				break;
			default:
				GuiUtils.PopUpMessages.errorMsg("Wrong configuration.");
				break;
			}
		} catch (FileNotFoundException | NoSuchFileException e) {
			GuiUtils.PopUpMessages.errorMsg("Some file(s) doesn't exist");
		} catch (IOException e) {
			GuiUtils.PopUpMessages.errorMsg("Can't read/write file: " + e.getMessage());
		} catch (IllegalArgumentException e) {
			GuiUtils.PopUpMessages.errorMsg(e.getMessage());
		} catch (Exception e) {
			System.err.println("[Error] " + e.getMessage());
			GuiUtils.PopUpMessages.errorMsg(e.getMessage());
		}
	}

	private FeistelMainGui(String initialPlainPath, String initialCipherPath, String initialKeyPath) {
		try {
			GuiUtils.setWinSevenStyle();
		} catch (GuiUtils.GuiException e) {
			GuiUtils.PopUpMessages.errorMsg("can't display in system style!");
		}

		panel = new JPanel(null);
		setContentPane(panel);

		setupViewA(initialPlainPath, initialCipherPath, initialKeyPath);
		setupViewB();
		setupViewSwitcher();
		addButtonsToViews();

		setSize(WINDOW_SIZE);
		setMinimumSize(WINDOW_SIZE);
		setResizable(!isViewA);
		setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
		setLocation((GuiUtils.getScreenWidth() - getWidth()) / 2, (GuiUtils.getScreenHeight() - getHeight()) / 2);
		GuiUtils.PopUpMessages.dialogParent = this;

		panel.addComponentListener(new ComponentAdapter() {
			public void componentResized(ComponentEvent evt) {
				layoutComponents();
			}
		});
		addWindowListener(new WindowAdapter() {
			@Override
			public void windowClosing(WindowEvent e) {
				liveExecutor.shutdownNow();
			}
		});

		setVisible(true);
		layoutComponents();
	}

	private void layoutComponents() {
		int contentW = panel.getWidth();
		int contentH = panel.getHeight();
		if (contentW <= 0 || contentH <= 0) {
			return;
		}

		int fullW = contentW - 2 * PAD;
		viewSwitcherButton.setBounds(PAD, PAD, fullW, SWITCHER_HEIGHT);
		int topY = PAD + SWITCHER_HEIGHT + GAP;

		// File mode (viewA): 3 aligned label+field rows + 3 equal action buttons.
		int fileFieldX = PAD + FILE_LABEL_WIDTH + GAP;
		int fileFieldW = contentW - fileFieldX - PAD;
		int rowStep = ROW_HEIGHT + GAP;
		plainTextButton.setBounds(PAD, topY, FILE_LABEL_WIDTH, ROW_HEIGHT);
		plainTextField.setBounds(fileFieldX, topY, fileFieldW, ROW_HEIGHT);
		cipherTextButton.setBounds(PAD, topY + rowStep, FILE_LABEL_WIDTH, ROW_HEIGHT);
		cipherTextField.setBounds(fileFieldX, topY + rowStep, fileFieldW, ROW_HEIGHT);
		keyButton.setBounds(PAD, topY + 2 * rowStep, FILE_LABEL_WIDTH, ROW_HEIGHT);
		keyField.setBounds(fileFieldX, topY + 2 * rowStep, fileFieldW, ROW_HEIGHT);

		int actionY = topY + 3 * rowStep;
		int actionH = contentH - actionY - PAD;
		int btnW = (fullW - 2 * GAP) / 3;
		int verifyX = PAD + 2 * (btnW + GAP);
		encryptButton.setBounds(PAD, actionY, btnW, actionH);
		decryptButton.setBounds(PAD + btnW + GAP, actionY, btnW, actionH);
		verifyButton.setBounds(verifyX, actionY, contentW - verifyX - PAD, actionH);

		// Text/LIVE mode (viewB): bottom 2 rows anchored to bottom, text area fills remaining space.
		int liveFieldX = PAD + LIVE_LABEL_WIDTH + GAP;
		int liveFieldW = contentW - liveFieldX - PAD;
		int cipherY = contentH - PAD - ROW_HEIGHT;
		int keyY = cipherY - GAP - ROW_HEIGHT;
		int plainH = keyY - GAP - topY;
		otfPlainTextButton.setBounds(PAD, topY, LIVE_LABEL_WIDTH, plainH);
		otfPlainTextFrame.setBounds(liveFieldX, topY, liveFieldW, plainH);
		otfKeyButton.setBounds(PAD, keyY, LIVE_LABEL_WIDTH, ROW_HEIGHT);
		otfKeyText.setBounds(liveFieldX, keyY, liveFieldW, ROW_HEIGHT);
		otfCipherTextButton.setBounds(PAD, cipherY, LIVE_LABEL_WIDTH, ROW_HEIGHT);
		otfCipherText.setBounds(liveFieldX, cipherY, liveFieldW, ROW_HEIGHT);
	}

	private void viewSwitcher() {
		isViewA = !isViewA;
		setResizable(!isViewA);
		setMinimumSize(isViewA ? null : WINDOW_SIZE);
		setTitle(getGuiTitle(isViewA));
		setViewVisible(viewA, isViewA);
		setViewVisible(viewB, !isViewA);
		viewSwitcherButton.setText(getSwitcherText(isViewA));
		viewSwitcherButton.setToolTipText("switch to > " + getGuiTitle(!isViewA));
		layoutComponents();
	}

	private static void setViewVisible(List<JComponent> components, boolean visible) {
		for (JComponent component : components) {
			component.setVisible(visible);
		}
	}

	private void addButtonsToViews() {
		Collections.addAll(viewA,
				plainTextButton, cipherTextButton, keyButton,
				encryptButton, decryptButton, verifyButton,
				plainTextField, cipherTextField, keyField);
		setViewVisible(viewA, isViewA);

		Collections.addAll(viewB,
				otfPlainTextFrame, otfKeyText, otfCipherText,
				otfPlainTextButton, otfKeyButton, otfCipherTextButton);
		setViewVisible(viewB, !isViewA);
	}

	private void setupViewSwitcher() {
		viewSwitcherButton = new JButton(getSwitcherText(isViewA));
		viewSwitcherButton.setFont(viewSwitcherButton.getFont().deriveFont(Font.BOLD));
		viewSwitcherButton.setMargin(new Insets(0, 0, 0, 0));
		viewSwitcherButton.setToolTipText("switch to > " + getGuiTitle(!isViewA));
		viewSwitcherButton.addActionListener(event -> viewSwitcher());
		panel.add(viewSwitcherButton);
	}

	private void setupViewA(String initialPlainPath, String initialCipherPath, String initialKeyPath) {
		setTitle(getGuiTitle(isViewA));

		plainTextField = new JTextField(initialPlainPath);
		cipherTextField = new JTextField(initialCipherPath);
		keyField = new JTextField(initialKeyPath);

		plainTextButton = new JButton("Plain-Text file:");
		plainTextButton.addActionListener(event -> selectFile(plainTextField));

		cipherTextButton = new JButton("Cipher-Text file:");
		cipherTextButton.addActionListener(event -> selectFile(cipherTextField));

		keyButton = new JButton("Key file:");
		keyButton.addActionListener(event -> selectFile(keyField));

		CompoundBorder actionBorder = new CompoundBorder(new LineBorder(Color.BLACK), new EmptyBorder(0, 0, 0, 0));
		encryptButton = new JButton("ENCRYPT");
		encryptButton.setBorder(actionBorder);
		encryptButton.addActionListener(event -> encrypt());

		decryptButton = new JButton("DECRYPT");
		decryptButton.setBorder(actionBorder);
		decryptButton.addActionListener(event -> decrypt());

		verifyButton = new JButton("VERIFY");
		verifyButton.setBorder(actionBorder);
		verifyButton.addActionListener(event -> verify());

		panel.add(plainTextButton);
		panel.add(cipherTextButton);
		panel.add(keyButton);
		panel.add(encryptButton);
		panel.add(decryptButton);
		panel.add(verifyButton);
		panel.add(plainTextField);
		panel.add(cipherTextField);
		panel.add(keyField);
	}

	private void setupViewB() {
		setTitle(getGuiTitle(isViewA));

		otfPlainTextButton = new JButton("<html><center>type text:<br><br>or<br>click-to-paste</center></html>");
		otfPlainTextButton.setFont(otfPlainTextButton.getFont().deriveFont(Font.PLAIN));
		otfPlainTextButton.setMargin(new Insets(0, 0, 0, 0));
		otfPlainTextButton.addActionListener(event -> {
			try {
				otfPlainText.setText(clipboard.getClipboardContents());
			} catch (GuiUtils.GuiException e) {
				GuiUtils.PopUpMessages.errorMsg("Can't read text from clipboard.");
			}
		});

		otfKeyButton = new JButton("<html><center><font size='2'>type key:<br>click-for-random</font></center></html>");
		otfKeyButton.setFont(otfKeyButton.getFont().deriveFont(Font.PLAIN));
		otfKeyButton.setMargin(new Insets(0, 0, 0, 0));
		otfKeyButton.addActionListener(event -> {
			byte[] randomBytes = new byte[6];
			rnd.nextBytes(randomBytes);
			otfKeyText.setText(Base64.getEncoder().encodeToString(randomBytes));
		});

		otfCipherTextButton = new JButton("<html><center><font size='2'>cipher text:<br>click-to-copy</font></center></html>");
		otfCipherTextButton.setFont(otfCipherTextButton.getFont().deriveFont(Font.PLAIN));
		otfCipherTextButton.setMargin(new Insets(0, 0, 0, 0));
		otfCipherTextButton.addActionListener(event -> clipboard.setClipboardContents(otfCipherText.getText()));

		otfPlainText = new JTextArea();
		otfPlainText.setLineWrap(true);
		otfPlainTextFrame = new JScrollPane(otfPlainText);
		Font orig = otfPlainText.getFont();
		otfPlainText.setFont(new Font(orig.getFontName(), orig.getStyle(), 12));
		otfPlainText.addKeyListener(new KeyListener() {
			public void keyPressed(KeyEvent e) {
				if (e.isControlDown() && e.isShiftDown()) {
					if (e.getKeyLocation() == 3) {
						otfPlainText.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
						otfPlainTextFrame.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
					} else if (e.getKeyLocation() == 2) {
						otfPlainText.setComponentOrientation(ComponentOrientation.LEFT_TO_RIGHT);
						otfPlainTextFrame.setComponentOrientation(ComponentOrientation.LEFT_TO_RIGHT);
					}
				}
			}

			public void keyTyped(KeyEvent e) {
			}

			public void keyReleased(KeyEvent e) {
			}
		});
		otfPlainText.getDocument().addDocumentListener(liveUpdateListener("104"));

		otfKeyText = new JTextField("Temp_Key");
		((AbstractDocument) otfKeyText.getDocument()).setDocumentFilter(new Utf8ByteLimitFilter(8));
		otfKeyText.getDocument().addDocumentListener(liveUpdateListener("105"));

		otfCipherText = new JTextField();
		otfCipherText.addActionListener(event -> {
			try {
				String result = onTheFlyDecoding(otfCipherText.getText(), otfKeyText.getText());
				otfPlainText.setText(result);
			} catch (IllegalArgumentException e) {
				GuiUtils.PopUpMessages.errorMsg(e.getMessage());
			} catch (Exception e) {
				GuiUtils.PopUpMessages.errorMsg("ERROR (106): " + e.getMessage());
			}
		});

		panel.add(otfPlainTextFrame);
		panel.add(otfKeyText);
		panel.add(otfCipherText);
		panel.add(otfPlainTextButton);
		panel.add(otfKeyButton);
		panel.add(otfCipherTextButton);
	}

	private DocumentListener liveUpdateListener(String errorCode) {
		return new DocumentListener() {
			public void insertUpdate(DocumentEvent e) {
				scheduleLiveCipher(errorCode);
			}

			public void removeUpdate(DocumentEvent e) {
				scheduleLiveCipher(errorCode);
			}

			public void changedUpdate(DocumentEvent e) {
				scheduleLiveCipher(errorCode);
			}
		};
	}

	private void scheduleLiveCipher(String errorCode) {
		String text = otfPlainText.getText();
		String key = otfKeyText.getText();
		long seq = liveSequence.incrementAndGet();
		if (text.isEmpty()) {
			otfCipherText.setText("");
			return;
		}
		liveExecutor.execute(() -> {
			try {
				String encoded = onTheFlyEncoding(text, key);
				SwingUtilities.invokeLater(() -> {
					if (liveSequence.get() == seq) {
						otfCipherText.setText(encoded);
					}
				});
			} catch (Exception e) {
				SwingUtilities.invokeLater(() -> {
					if (liveSequence.get() == seq) {
						GuiUtils.PopUpMessages.errorMsg("ERROR (" + errorCode + "): " + e.getMessage());
					}
				});
			}
		});
	}

	@FunctionalInterface
	private interface FileAction {
		void run() throws Exception;
	}

	private void runFileAction(FileAction action, String errorCode) {
		try {
			action.run();
		} catch (FileNotFoundException | NoSuchFileException e) {
			GuiUtils.PopUpMessages.errorMsg("Some file(s) doesn't exist");
		} catch (IOException e) {
			GuiUtils.PopUpMessages.errorMsg("Can't read/write file: " + e.getMessage());
		} catch (IllegalArgumentException e) {
			GuiUtils.PopUpMessages.errorMsg(e.getMessage());
		} catch (Exception e) {
			GuiUtils.PopUpMessages.errorMsg("ERROR (" + errorCode + "): " + e.getMessage());
		}
	}

	private void encrypt() {
		runFileAction(() -> {
			byte[] key = Feistel.loadKey(keyField.getText());
			Feistel.encryptFile(plainTextField.getText(), cipherTextField.getText(), key);
			GuiUtils.PopUpMessages.encMsg(true);
		}, "100");
	}

	private void decrypt() {
		runFileAction(() -> {
			byte[] key = Feistel.loadKey(keyField.getText());
			Feistel.decryptFile(cipherTextField.getText(), plainTextField.getText(), key);
			GuiUtils.PopUpMessages.decMsg(true);
		}, "101");
	}

	private void verify() {
		runFileAction(() -> {
			byte[] key = Feistel.loadKey(keyField.getText());
			GuiUtils.PopUpMessages.verifyMsg(Feistel.verify(plainTextField.getText(), cipherTextField.getText(), key));
		}, "102");
	}

	private void selectFile(JTextField field) {
		File selected = GuiUtils.fileSelector();
		if (selected != null) {
			field.setText(selected.getAbsolutePath());
		}
	}

	private static byte[] normalizeKey(String key) {
		byte[] keyBytes = key.getBytes(StandardCharsets.UTF_8);
		if (keyBytes.length < 8) {
			byte[] padded = new byte[8];
			System.arraycopy(keyBytes, 0, padded, 0, keyBytes.length);
			return padded;
		}
		return keyBytes;
	}

	private static String onTheFlyEncoding(String input, String key) {
		byte[] cipherTextBytes = Feistel.encrypt(input.getBytes(StandardCharsets.UTF_8), normalizeKey(key));
		return Base64.getEncoder().encodeToString(cipherTextBytes);
	}

	private static String onTheFlyDecoding(String input, String key) {
		byte[] cipherTextBytes = Base64.getDecoder().decode(input.getBytes(StandardCharsets.UTF_8));
		return new String(Feistel.decrypt(cipherTextBytes, normalizeKey(key)), StandardCharsets.UTF_8);
	}

	private static String getGuiTitle(boolean state) {
		return "Feistel " + (state ? "File" : "LIVE") + " Encrypter-Decrypter";
	}

	private static String getSwitcherText(boolean currentIsViewA) {
		return "Switch to " + (currentIsViewA ? "Text" : "File") + " Encryption";
	}

	private static final class Utf8ByteLimitFilter extends DocumentFilter {
		private final int maxBytes;

		private Utf8ByteLimitFilter(int maxBytes) {
			this.maxBytes = maxBytes;
		}

		@Override
		public void insertString(FilterBypass fb, int offset, String string, AttributeSet attr)
				throws BadLocationException {
			if (string != null && fits(fb, offset, 0, string)) {
				super.insertString(fb, offset, string, attr);
			}
		}

		@Override
		public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs)
				throws BadLocationException {
			if (text == null || fits(fb, offset, length, text)) {
				super.replace(fb, offset, length, text, attrs);
			}
		}

		private boolean fits(FilterBypass fb, int offset, int length, String replacement)
				throws BadLocationException {
			String current = fb.getDocument().getText(0, fb.getDocument().getLength());
			String next = current.substring(0, offset) + replacement + current.substring(offset + length);
			return next.getBytes(StandardCharsets.UTF_8).length <= maxBytes;
		}
	}
}
