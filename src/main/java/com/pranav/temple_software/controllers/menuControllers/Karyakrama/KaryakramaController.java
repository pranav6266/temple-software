package com.pranav.temple_software.controllers.menuControllers.Karyakrama;
import com.pranav.temple_software.models.*;
import com.pranav.temple_software.repositories.DevoteeRepository;
import com.pranav.temple_software.repositories.KaryakramaReceiptRepository;
import com.pranav.temple_software.repositories.KaryakramaRepository;
import com.pranav.temple_software.repositories.OthersRepository;
import com.pranav.temple_software.utils.DatabaseManager;
import com.pranav.temple_software.utils.ReceiptPrinter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.stage.Stage;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class KaryakramaController {

	private static final Logger logger = LoggerFactory.getLogger(KaryakramaController.class);

	@FXML private TextField devoteeNameField;
	@FXML private TextField contactField;
	@FXML private TextArea addressField;
	@FXML private TextField panNumberField;
	@FXML private DatePicker receiptDatePicker;
	@FXML private ComboBox<Karyakrama> karyakramaComboBox;
	@FXML private ComboBox<Others> othersComboBox;
	@FXML private TextField amountField;
	@FXML private TableView<SevaEntry> othersTableView;
	@FXML private TableColumn<SevaEntry, String> otherNameColumn;
	@FXML private TableColumn<SevaEntry, Number> totalColumn;
	@FXML private Label totalAmountLabel;
	@FXML private RadioButton cashRadio;
	@FXML private RadioButton onlineRadio;
	@FXML private Button saveButton;

	@FXML private ComboBox<String> raashiComboBox;
	@FXML private ComboBox<String> nakshatraComboBox;

	private final KaryakramaRepository karyakramaRepository = new KaryakramaRepository();
	private final OthersRepository othersRepository = OthersRepository.getInstance();
	private final KaryakramaReceiptRepository receiptRepository = new KaryakramaReceiptRepository();
	private final DevoteeRepository devoteeRepository = new DevoteeRepository();
	private final ObservableList<SevaEntry> selectedOthers = FXCollections.observableArrayList();
	private final ReceiptPrinter receiptPrinter = new ReceiptPrinter();

	// --- NEW FIELDS for 2-way Rashi/Nakshatra binding ---
	private final Map<String, List<String>> rashiToNakshatraMap = new HashMap<>();
	private final Map<String, String> nakshatraToRashiMap = new HashMap<>();
	private final ObservableList<String> allRashis;
	private final ObservableList<String> allNakshatras;
	private boolean isUpdatingNakshatra = false; // Flag to prevent infinite loops

	public KaryakramaController() {
		// --- NEW: Initialize master lists ---
		allRashis = FXCollections.observableArrayList(
				"ಆಯ್ಕೆ", "ಮೇಷ", "ವೃಷಭ", "ಮಿಥುನ", "ಕರ್ಕಾಟಕ", "ಸಿಂಹ", "ಕನ್ಯಾ",
				"ತುಲಾ", "ವೃಶ್ಚಿಕ", "ಧನು", "ಮಕರ", "ಕುಂಭ", "ಮೀನ"
		);
		allNakshatras = FXCollections.observableArrayList(
				"ಆಯ್ಕೆ", "ಅಶ್ವಿನಿ", "ಭರಣಿ", "ಕೃತ್ತಿಕ", "ರೋಹಿಣಿ", "ಮೃಗಶಿರ", "ಆರ್ದ್ರ",
				"ಪುನರ್ವಸು", "ಪುಷ್ಯ", "ಆಶ್ಲೇಷ", "ಮಘ", "ಪೂರ್ವ", "ಉತ್ತರ", "ಹಸ್ತ", "ಚಿತ್ರ",
				"ಸ್ವಾತಿ", "ವಿಶಾಖ", "ಅನುರಾಧ", "ಜೇಷ್ಠ", "ಮೂಲ", "ಪೂರ್ವಾಷಾಢ", "ಉತ್ತರಾಷಾಢ",
				"ಶ್ರವಣ", "ಧನಿಷ್ಠ", "ಶತಭಿಷ", "ಪೂರ್ವಾಭಾದ್ರ", "ಉತ್ತರಾಭಾದ್ರ", "ರೇವತಿ"
		);

		// Initialize both maps
		initializeRashiMaps();
	}

	@FXML
	public void initialize() {
		receiptDatePicker.setValue(LocalDate.now());
		setupDevoteeFields();
		setupSelections();
		setupTableView();
		updateTotal();

		// --- MODIFIED: Call new listener setup ---
		setupNakshatraToRashiListener();

		devoteeNameField.setTextFormatter(new TextFormatter<>(change -> {
			change.setText(change.getText().toUpperCase());
			return change;
		}));
		addressField.setTextFormatter(new TextFormatter<>(change -> {
			change.setText(change.getText().toUpperCase());
			return change;
		}));
	}

	private void setupDevoteeFields() {
		contactField.textProperty().addListener((_, _, newValue) -> {
			if (newValue != null) {
				String digitsOnly = newValue.replaceAll("\\D", "");
				if (digitsOnly.length() > 10) {
					digitsOnly = digitsOnly.substring(0, 10);
				}

				if (!digitsOnly.equals(newValue)) {
					contactField.setText(digitsOnly);
				}

				if (digitsOnly.length() == 10) {
					// --- MODIFIED: Wrap populateDevoteeDetails in the flag ---
					isUpdatingNakshatra = true;
					devoteeRepository.findLatestDevoteeDetailsByPhone(digitsOnly)
							.ifPresent(details -> Platform.runLater(() -> {
								populateDevoteeDetails(details);
								isUpdatingNakshatra = false;
							}));
					if (!devoteeRepository.findLatestDevoteeDetailsByPhone(digitsOnly).isPresent()) {
						isUpdatingNakshatra = false; // Ensure flag is reset if no devotee is found
					}
					// --- END MODIFICATION ---
				}
			}
		});
	}
	private void populateDevoteeDetails(DevoteeDetails details) {
		devoteeNameField.setText(details.getName());
		addressField.setText(details.getAddress());
		panNumberField.setText(details.getPanNumber());

		// --- MODIFIED: Set Nakshatra first, then Rashi ---
		if (details.getNakshatra() != null && !details.getNakshatra().isEmpty()) {
			nakshatraComboBox.setValue(details.getNakshatra());
		} else {
			nakshatraComboBox.getSelectionModel().selectFirst();
		}

		if (details.getRashi() != null && !details.getRashi().isEmpty()) {
			raashiComboBox.setValue(details.getRashi());
		} else {
			if (details.getNakshatra() == null || details.getNakshatra().isEmpty()) {
				raashiComboBox.getSelectionModel().selectFirst();
			}
		}
	}

	private void setupSelections() {
		karyakramaComboBox.setItems(FXCollections.observableArrayList(karyakramaRepository.getAllKaryakramagalu()));
		othersComboBox.setItems(FXCollections.observableArrayList(othersRepository.getAllOthers()));
	}

	private void setupTableView() {
		otherNameColumn.setCellValueFactory(new PropertyValueFactory<>("name"));
		totalColumn.setCellValueFactory(new PropertyValueFactory<>("totalAmount"));
		othersTableView.setItems(selectedOthers);
	}

	@FXML
	private void handleAddOther() {
		Others selectedOther = othersComboBox.getValue();
		String amountStr = amountField.getText();
		if (selectedOther == null) {
			showAlert(Alert.AlertType.WARNING, "Invalid Input", "Please select an 'Other' item.");
			return;
		}

		double amount;
		try {
			amount = Double.parseDouble(amountStr);
			if (amount <= 0) {
				showAlert(Alert.AlertType.WARNING, "Invalid Amount", "Amount must be greater than zero.");
				return;
			}
		} catch (NumberFormatException e) {
			showAlert(Alert.AlertType.WARNING, "Invalid Amount", "Please enter a valid number for the amount.");
			return;
		}

		SevaEntry newEntry = new SevaEntry(selectedOther.getName(), amount);
		newEntry.setQuantity(1);
		selectedOthers.add(newEntry);

		othersTableView.refresh();
		updateTotal();

		othersComboBox.getSelectionModel().clearSelection();
		amountField.clear();
	}

	// Add this field at the top
	private final com.pranav.temple_software.services.ValidationServices validationServices = new com.pranav.temple_software.services.ValidationServices();

	@FXML
	private void handleSaveAndPrint() {
		if (!validateInput()) return;

		Karyakrama selectedKaryakrama = karyakramaComboBox.getValue();
		double totalAmount = selectedOthers.stream().mapToDouble(SevaEntry::getTotalAmount).sum();
		String paymentMode = cashRadio.isSelected() ? "Cash" : "Online";

		// --- CENTRALIZED VALIDATION CHECK ---
		String errorMsg = validationServices.validateTransaction(
				contactField.getText(),
				totalAmount,
				paymentMode,
				panNumberField.getText()
		);

		if (errorMsg != null) {
			showAlert(Alert.AlertType.WARNING, "Transaction Validation Failed", errorMsg);
			if (errorMsg.contains("Cash Limit Exceeded")) {
				onlineRadio.setSelected(true);
			}
			return;
		}
		// ------------------------------------

		String rashiValue = raashiComboBox.getValue();
		String finalRashi = (rashiValue != null && rashiValue.equals("ಆಯ್ಕೆ")) ? "" : rashiValue;
		String nakshatra = nakshatraComboBox.getValue();
		String finalNakshatra = (nakshatra != null && nakshatra.equals("ಆಯ್ಕೆ")) ? "" : nakshatra;

		// 1. Create Temp Data Object (Predicted ID for preview)
		int predictedReceiptNo = receiptRepository.getNextPredictedReceiptNumber();
		KaryakramaReceiptData tempReceiptData = new KaryakramaReceiptData(
				predictedReceiptNo, devoteeNameField.getText(), contactField.getText(), addressField.getText(),
				panNumberField.getText(), finalRashi, finalNakshatra,
				selectedKaryakrama.getName(), receiptDatePicker.getValue(),
				new ArrayList<>(selectedOthers),
				totalAmount, paymentMode
		);

		// 2. Define Lazy Save Action
		java.util.function.Supplier<Integer> lazySaveAction = () -> {
			// Hold the save lock across allocation through commit so the explicit
			// MAX+1 number cannot race another save (the repository re-enters it).
			synchronized (DatabaseManager.RECEIPT_SAVE_LOCK) {
			int actualSavedId = -1;
			Connection conn = null;
			try {
				conn = DatabaseManager.getConnection();
				conn.setAutoCommit(false);

				actualSavedId = receiptRepository.saveReceipt(conn, tempReceiptData);

				if (actualSavedId != -1) {
					boolean itemsSaved = receiptRepository.saveReceiptItems(conn, actualSavedId, tempReceiptData.getSevas());
					if (itemsSaved) {
						conn.commit();
						logger.info("Karyakrama receipt {} committed successfully (header + {} item(s), devotee '{}', karyakrama '{}', amount {}, mode {})",
								actualSavedId, tempReceiptData.getSevas().size(), tempReceiptData.getDevoteeName(),
								tempReceiptData.getKaryakramaName(), tempReceiptData.getTotalAmount(), tempReceiptData.getPaymentMode());
						return actualSavedId;
					} else {
						conn.rollback();
						logger.warn("Karyakrama receipt {} rolled back because saving its items failed; number {} NOT consumed and will be reused by the next successful save. Devotee '{}', amount {}",
								actualSavedId, actualSavedId, tempReceiptData.getDevoteeName(), tempReceiptData.getTotalAmount());
						return -1;
					}
				} else {
					conn.rollback();
					logger.warn("Karyakrama receipt header save failed (no number allocated); rolled back, no number consumed. Devotee '{}', amount {}",
							tempReceiptData.getDevoteeName(), tempReceiptData.getTotalAmount());
					return -1;
				}
			} catch (SQLException e) {
				if (conn != null) {
					try { conn.rollback(); } catch (SQLException ex) { /* Original failure is logged below */ }
				}
				if (actualSavedId > 0) {
					logger.error("Karyakrama receipt save FAILED after number {} was allocated; transaction rolled back, number {} NOT consumed and will be reused by the next successful save. Devotee '{}', karyakrama '{}', amount {}, mode {}. Reason: {}",
							actualSavedId, actualSavedId, tempReceiptData.getDevoteeName(), tempReceiptData.getKaryakramaName(),
							tempReceiptData.getTotalAmount(), tempReceiptData.getPaymentMode(), e.getMessage(), e);
				} else {
					logger.error("Karyakrama receipt save FAILED before a receipt number was allocated; transaction rolled back, no number consumed. Devotee '{}', karyakrama '{}', amount {}, mode {}. Reason: {}",
							tempReceiptData.getDevoteeName(), tempReceiptData.getKaryakramaName(),
							tempReceiptData.getTotalAmount(), tempReceiptData.getPaymentMode(), e.getMessage(), e);
				}
				return -1;
			} finally {
				if (conn != null) {
					try { conn.close(); } catch (SQLException e) { /* Log error */ }
				}
			}
			}
		};

		// 3. Setup Callbacks
		java.util.function.Consumer<Boolean> afterActionCallback = (success) -> {
			if(success) {
				Platform.runLater(this::closeWindow);
			}
		};

		Runnable onDialogClosed = this::closeWindow;
		Stage ownerStage = (Stage) saveButton.getScene().getWindow();

		receiptPrinter.showKaryakramaPrintPreview(tempReceiptData, ownerStage, afterActionCallback, onDialogClosed, lazySaveAction);
	}

	private boolean validateInput() {
		if (karyakramaComboBox.getValue() == null) {
			showAlert(Alert.AlertType.WARNING, "Validation Error", "Please select a Karyakrama.");
			return false;
		}
		if (devoteeNameField.getText().trim().isEmpty()) {
			showAlert(Alert.AlertType.WARNING, "Validation Error", "Devotee Name is required.");
			return false;
		}
		if (selectedOthers.isEmpty()) {
			showAlert(Alert.AlertType.WARNING, "Validation Error", "Please add at least one 'other' item to the receipt.");
			return false;
		}
		if (!cashRadio.isSelected() && !onlineRadio.isSelected()) {
			showAlert(Alert.AlertType.WARNING, "Validation Error", "Please select a payment method.");
			return false;
		}
		return true;
	}

	private void updateTotal() {
		double total = selectedOthers.stream().mapToDouble(SevaEntry::getTotalAmount).sum();
		totalAmountLabel.setText(String.format("₹%.2f", total));
	}

	private void showAlert(Alert.AlertType type, String title, String message) {
		Alert alert = new Alert(type);
		if (saveButton != null && saveButton.getScene() != null) {
			alert.initOwner(saveButton.getScene().getWindow());
		}
		alert.setTitle(title);
		alert.setHeaderText(null);
		alert.setContentText(message);
		alert.showAndWait();
	}

	@FXML
	private void closeWindow() {
		Stage stage = (Stage) saveButton.getScene().getWindow();
		stage.close();
	}

	// --- *** NEW, REVERSIBLE LISTENER LOGIC *** ---
	private void initializeRashiMaps() {
		// Forward Map (Rashi -> Nakshatras)
		rashiToNakshatraMap.put("ಮೇಷ", Arrays.asList("ಅಶ್ವಿನಿ", "ಭರಣಿ", "ಕೃತ್ತಿಕ"));
		rashiToNakshatraMap.put("ವೃಷಭ", Arrays.asList("ಕೃತ್ತಿಕ", "ರೋಹಿಣಿ", "ಮೃಗಶಿರ"));
		rashiToNakshatraMap.put("ಮಿಥುನ", Arrays.asList("ಮೃಗಶಿರ", "ಆರ್ದ್ರ", "ಪುನರ್ವಸು"));
		rashiToNakshatraMap.put("ಕರ್ಕಾಟಕ", Arrays.asList("ಪುನರ್ವಸು", "ಪುಷ್ಯ", "ಆಶ್ಲೇಷ"));
		rashiToNakshatraMap.put("ಸಿಂಹ", Arrays.asList("ಮಘ", "ಪೂರ್ವ", "ಉತ್ತರ"));
		rashiToNakshatraMap.put("ಕನ್ಯಾ", Arrays.asList("ಉತ್ತರ", "ಹಸ್ತ", "ಚಿತ್ರ"));
		rashiToNakshatraMap.put("ತುಲಾ", Arrays.asList("ಚಿತ್ರ", "ಸ್ವಾತಿ", "ವಿಶಾಖ"));
		rashiToNakshatraMap.put("ವೃಶ್ಚಿಕ", Arrays.asList("ವಿಶಾಖ", "ಅನುರಾಧ", "ಜೇಷ್ಠ"));
		rashiToNakshatraMap.put("ಧನು", Arrays.asList("ಮೂಲ", "ಪೂರ್ವಾಷಾಢ", "ಉತ್ತರಾಷಾಢ"));
		rashiToNakshatraMap.put("ಮಕರ", Arrays.asList("ಉತ್ತರಾಷಾಢ", "ಶ್ರವಣ", "ಧನಿಷ್ಠ"));
		rashiToNakshatraMap.put("ಕುಂಭ", Arrays.asList("ಧನಿಷ್ಠ", "ಶತಭಿಷ", "ಪೂರ್ವಾಭಾದ್ರ"));
		rashiToNakshatraMap.put("ಮೀನ", Arrays.asList("ಪೂರ್ವಾಭಾದ", "ಉತ್ತರಾಭಾದ್ರ", "ರೇವತಿ"));

		// Reverse Map (Nakshatra -> Rashi)
		nakshatraToRashiMap.put("ಅಶ್ವಿನಿ", "ಮೇಷ");
		nakshatraToRashiMap.put("ಭರಣಿ", "ಮೇಷ");
		nakshatraToRashiMap.put("ಕೃತ್ತಿಕ", "ಮೇಷ");
		nakshatraToRashiMap.put("ರೋಹಿಣಿ", "ವೃಷಭ");
		nakshatraToRashiMap.put("ಮೃಗಶಿರ", "ವೃಷಭ");
		nakshatraToRashiMap.put("ಆರ್ದ್ರ", "ಮಿಥುನ");
		nakshatraToRashiMap.put("ಪುನರ್ವಸು", "ಮಿಥುನ");
		nakshatraToRashiMap.put("ಪುಷ್ಯ", "ಕರ್ಕಾಟಕ");
		nakshatraToRashiMap.put("ಆಶ್ಲೇಷ", "ಕರ್ಕಾಟಕ");
		nakshatraToRashiMap.put("ಮಘ", "ಸಿಂಹ");
		nakshatraToRashiMap.put("ಪೂರ್ವ", "ಸಿಂಹ");
		nakshatraToRashiMap.put("ಉತ್ತರ", "ಸಿಂಹ");
		nakshatraToRashiMap.put("ಹಸ್ತ", "ಕನ್ಯಾ");
		nakshatraToRashiMap.put("ಚಿತ್ರ", "ಕನ್ಯಾ");
		nakshatraToRashiMap.put("ಸ್ವಾತಿ", "ತುಲಾ");
		nakshatraToRashiMap.put("ವಿಶಾಖ", "ತುಲಾ");
		nakshatraToRashiMap.put("ಅನುರಾಧ", "ವೃಶ್ಚಿಕ");
		nakshatraToRashiMap.put("ಜೇಷ್ಠ", "ವೃಶ್ಚಿಕ");
		nakshatraToRashiMap.put("ಮೂಲ", "ಧನು");
		nakshatraToRashiMap.put("ಪೂರ್ವಾಷಾಢ", "ಧನು");
		nakshatraToRashiMap.put("ಉತ್ತರಾಷಾಢ", "ಧನು");
		nakshatraToRashiMap.put("ಶ್ರವಣ", "ಮಕರ");
		nakshatraToRashiMap.put("ಧನಿಷ್ಠ", "ಮಕರ");
		nakshatraToRashiMap.put("ಶತಭಿಷ", "ಕುಂಭ");
		nakshatraToRashiMap.put("ಪೂರ್ವಾಭಾದ್ರ", "ಕುಂಭ");
		nakshatraToRashiMap.put("ಉತ್ತರಾಭಾದ್ರ", "ಮೀನ");
		nakshatraToRashiMap.put("ರೇವತಿ", "ಮೀನ");
	}

	// --- THIS METHOD IS NOW OBSOLETE ---
	private void populateRashiComboBox() {
		// This is now handled by setupNakshatraToRashiListener
	}

	// --- THIS METHOD IS REPLACED ---
	private void setupRashiNakshatraListener() {
		// This method is now obsolete and replaced by setupNakshatraToRashiListener
	}

	private void setupNakshatraToRashiListener() {
		// 1. Populate both boxes with all items
		raashiComboBox.setItems(allRashis);
		nakshatraComboBox.setItems(allNakshatras);
		raashiComboBox.getSelectionModel().selectFirst();
		nakshatraComboBox.getSelectionModel().selectFirst();

		// 2. Add listener to Rashi ComboBox (Rashi -> filters Nakshatra)
		raashiComboBox.getSelectionModel().selectedItemProperty().addListener(
				(_, _, selectedRashi) -> {
					if (isUpdatingNakshatra) return;
					isUpdatingNakshatra = true;

					if (selectedRashi == null || selectedRashi.equals("ಆಯ್ಕೆ")) {
						nakshatraComboBox.setItems(allNakshatras);
						nakshatraComboBox.getSelectionModel().selectFirst();
					} else {
						List<String> nakshatrasForRashi = rashiToNakshatraMap.get(selectedRashi);
						if (nakshatrasForRashi != null) {
							ObservableList<String> nakshatraItems = FXCollections.observableArrayList(nakshatrasForRashi);
							nakshatraItems.addFirst("ಆಯ್ಕೆ");
							nakshatraComboBox.setItems(nakshatraItems);
							String currentNakshatra = nakshatraComboBox.getValue();
							if (!nakshatraItems.contains(currentNakshatra)) {
								nakshatraComboBox.getSelectionModel().selectFirst();
							}
						}
					}
					isUpdatingNakshatra = false;
				});

		// 3. Add listener to Nakshatra ComboBox (Nakshatra -> selects Rashi)
		nakshatraComboBox.getSelectionModel().selectedItemProperty().addListener(
				(_, _, selectedNakshatra) -> {
					if (isUpdatingNakshatra) return;
					isUpdatingNakshatra = true;

					if (selectedNakshatra == null || selectedNakshatra.equals("ಆಯ್ಕೆ")) {
						raashiComboBox.setItems(allRashis);
						raashiComboBox.getSelectionModel().selectFirst();
					} else {
						String rashi = nakshatraToRashiMap.get(selectedNakshatra);
						if (rashi != null) {
							List<String> mappedRashis = new ArrayList<>();
							for (Map.Entry<String, List<String>> entry : rashiToNakshatraMap.entrySet()) {
								if (entry.getValue().contains(selectedNakshatra)) {
									mappedRashis.add(entry.getKey());
								}
							}

							if (mappedRashis.size() > 1) {
								mappedRashis.addFirst("ಆಯ್ಕೆ");
								raashiComboBox.setItems(FXCollections.observableArrayList(mappedRashis));
								raashiComboBox.setValue(rashi);
							} else if (mappedRashis.size() == 1) {
								raashiComboBox.setItems(allRashis);
								raashiComboBox.setValue(rashi);
							}
						}
					}
					isUpdatingNakshatra = false;
				});
	}
	// --- *** END OF NEW LOGIC *** ---
}