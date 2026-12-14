package com.pranav.temple_software.controllers.menuControllers.History;

import com.pranav.temple_software.models.PoojaDevoteeDetail;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

public class DevoteeDetailController {
	private static final Logger logger = LoggerFactory.getLogger(DevoteeDetailController.class);
	private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd-MM-yyyy");

	@FXML private Label titleLabel;
	@FXML private Label summaryLabel;
	@FXML private TableView<PoojaDevoteeDetail> devoteeTable;
	@FXML private TableColumn<PoojaDevoteeDetail, Integer> receiptIdColumn;
	@FXML private TableColumn<PoojaDevoteeDetail, String> devoteeNameColumn;
	@FXML private TableColumn<PoojaDevoteeDetail, String> rashiColumn;
	@FXML private TableColumn<PoojaDevoteeDetail, String> nakshatraColumn;
	@FXML private TableColumn<PoojaDevoteeDetail, LocalDate> dateColumn;
	@FXML private TableColumn<PoojaDevoteeDetail, Integer> quantityColumn;
	@FXML private TableColumn<PoojaDevoteeDetail, Double> poojaAmountColumn;
	@FXML private TableColumn<PoojaDevoteeDetail, Double> receiptTotalColumn;
	@FXML private TableColumn<PoojaDevoteeDetail, String> paymentModeColumn;

	private String itemName;
	private List<PoojaDevoteeDetail> details = List.of();

	@FXML
	public void initialize() {
		receiptIdColumn.setCellValueFactory(new PropertyValueFactory<>("receiptId"));
		devoteeNameColumn.setCellValueFactory(new PropertyValueFactory<>("devoteeName"));
		rashiColumn.setCellValueFactory(new PropertyValueFactory<>("rashi"));
		rashiColumn.setCellFactory(col -> blankPlaceholderCell());
		nakshatraColumn.setCellValueFactory(new PropertyValueFactory<>("nakshatra"));
		nakshatraColumn.setCellFactory(col -> blankPlaceholderCell());
		dateColumn.setCellValueFactory(new PropertyValueFactory<>("date"));
		dateColumn.setCellFactory(col -> new TableCell<>() {
			@Override
			protected void updateItem(LocalDate value, boolean empty) {
				super.updateItem(value, empty);
				setText(empty || value == null ? null : value.format(DATE_FMT));
				setAlignment(Pos.CENTER);
			}
		});
		quantityColumn.setCellValueFactory(new PropertyValueFactory<>("quantity"));
		quantityColumn.setCellFactory(col -> centerCell());
		poojaAmountColumn.setCellValueFactory(new PropertyValueFactory<>("poojaAmount"));
		poojaAmountColumn.setCellFactory(col -> moneyCell());
		receiptTotalColumn.setCellValueFactory(new PropertyValueFactory<>("receiptTotal"));
		receiptTotalColumn.setCellFactory(col -> moneyCell());
		paymentModeColumn.setCellValueFactory(new PropertyValueFactory<>("paymentMode"));
		paymentModeColumn.setCellFactory(col -> centerStringCell());
		receiptIdColumn.setCellFactory(col -> centerCell());
	}

	private TableCell<PoojaDevoteeDetail, Integer> centerCell() {
		return new TableCell<>() {
			@Override
			protected void updateItem(Integer value, boolean empty) {
				super.updateItem(value, empty);
				setText(empty || value == null ? null : value.toString());
				setAlignment(Pos.CENTER);
			}
		};
	}

	// Rashi/Nakshatra combos store the placeholder "ಆಯ್ಕೆ" (not selected) in
	// older rows; show it as blank in this list.
	private TableCell<PoojaDevoteeDetail, String> blankPlaceholderCell() {
		return new TableCell<>() {
			@Override
			protected void updateItem(String value, boolean empty) {
				super.updateItem(value, empty);
				setText(empty || value == null || value.isBlank() || value.equals("ಆಯ್ಕೆ") ? null : value);
			}
		};
	}

	private TableCell<PoojaDevoteeDetail, String> centerStringCell() {
		return new TableCell<>() {
			@Override
			protected void updateItem(String value, boolean empty) {
				super.updateItem(value, empty);
				setText(empty || value == null ? null : value);
				setAlignment(Pos.CENTER);
			}
		};
	}

	private TableCell<PoojaDevoteeDetail, Double> moneyCell() {
		return new TableCell<>() {
			@Override
			protected void updateItem(Double value, boolean empty) {
				super.updateItem(value, empty);
				setText(empty || value == null ? null : String.format("₹%.2f", value));
				setAlignment(Pos.CENTER);
			}
		};
	}

	public void setDetailData(String itemName, String itemTypeLabel, LocalDate fromDate, LocalDate toDate,
	                          String paymentMode, List<PoojaDevoteeDetail> details) {
		this.itemName = itemName;
		this.details = details == null ? List.of() : details;
		devoteeTable.setItems(FXCollections.observableArrayList(this.details));

		String dateText;
		if (fromDate == null && toDate == null) {
			dateText = "ಎಲ್ಲಾ ದಿನಾಂಕಗಳು";
		} else if (fromDate != null && fromDate.equals(toDate)) {
			dateText = fromDate.format(DATE_FMT);
		} else {
			dateText = (fromDate == null ? "..." : fromDate.format(DATE_FMT)) + " ರಿಂದ "
					+ (toDate == null ? "..." : toDate.format(DATE_FMT));
		}
		titleLabel.setText(itemName + " (" + itemTypeLabel + ") - " + dateText);

		int totalQty = this.details.stream().mapToInt(PoojaDevoteeDetail::getQuantity).sum();
		double totalPoojaAmount = this.details.stream().mapToDouble(PoojaDevoteeDetail::getPoojaAmount).sum();
		long cashCount = this.details.stream().filter(d -> "Cash".equals(d.getPaymentMode())).count();
		long onlineCount = this.details.stream().filter(d -> "Online".equals(d.getPaymentMode())).count();
		String paymentText = (paymentMode == null || paymentMode.equals("All")) ? "" : " | ಪಾವತಿ ವಿಧಾನ: " + paymentMode;
		summaryLabel.setText(String.format(
				"📋 ಭಕ್ತರು: %d | ಒಟ್ಟು: %d | 💰 ಪೂಜಾ ಮೊತ್ತ: ₹%.2f | ನಗದು: %d | ಆನ್ಲೈನ್: %d%s",
				this.details.size(), totalQty, totalPoojaAmount, cashCount, onlineCount, paymentText));
		logger.info("Opened devotee details for '{}' ({}), {}-{} payment={}, {} row(s), pooja total {}",
				itemName, itemTypeLabel, fromDate, toDate, paymentMode, this.details.size(), totalPoojaAmount);
	}

	@FXML
	private void handleExportToExcel() {
		if (details.isEmpty()) {
			showAlert("No Data", "There are no devotee details to export.");
			return;
		}
		FileChooser fileChooser = new FileChooser();
		fileChooser.setTitle("Save Excel File");
		fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel Files", "*.xlsx"));
		if (itemName != null && !itemName.isBlank()) {
			fileChooser.setInitialFileName(itemName.replaceAll("[\\\\/:*?\"<>|]", "_") + "_devotees.xlsx");
		}
		File file = fileChooser.showSaveDialog(devoteeTable.getScene().getWindow());
		if (file != null) {
			try (Workbook workbook = new XSSFWorkbook()) {
				Sheet sheet = workbook.createSheet("Devotee Details");
				Row headerRow = sheet.createRow(0);
				String[] headers = {"Receipt No", "Devotee Name", "Rashi", "Nakshatra", "Date",
						"Quantity", "Amount (this Pooja)", "Receipt Total", "Payment Mode"};
				for (int i = 0; i < headers.length; i++) {
					headerRow.createCell(i).setCellValue(headers[i]);
				}
				int rowNum = 1;
				for (PoojaDevoteeDetail detail : details) {
					Row row = sheet.createRow(rowNum++);
					row.createCell(0).setCellValue(detail.getReceiptId());
					row.createCell(1).setCellValue(detail.getDevoteeName() == null ? "" : detail.getDevoteeName());
					row.createCell(2).setCellValue(detail.getRashi() == null ? "" : detail.getRashi());
					row.createCell(3).setCellValue(detail.getNakshatra() == null ? "" : detail.getNakshatra());
					row.createCell(4).setCellValue(detail.getDate() == null ? "" : detail.getDate().format(DATE_FMT));
					row.createCell(5).setCellValue(detail.getQuantity());
					row.createCell(6).setCellValue(detail.getPoojaAmount());
					row.createCell(7).setCellValue(detail.getReceiptTotal());
					row.createCell(8).setCellValue(detail.getPaymentMode() == null ? "" : detail.getPaymentMode());
				}
				try (FileOutputStream fileOut = new FileOutputStream(file)) {
					workbook.write(fileOut);
				}
				logger.info("Exported {} devotee detail(s) for '{}' to {}", details.size(), itemName, file.getName());
				showAlert("Success", "Data exported successfully to " + file.getName());
			} catch (IOException e) {
				logger.error("Error exporting devotee details to Excel", e);
				showAlert("Error", "Failed to write the Excel file: " + e.getMessage());
			}
		}
	}

	@FXML
	private void closeWindow() {
		Stage stage = (Stage) devoteeTable.getScene().getWindow();
		if (stage != null) {
			stage.close();
		}
	}

	private void showAlert(String title, String message) {
		Alert alert = new Alert(Alert.AlertType.WARNING);
		alert.setTitle(title);
		alert.setHeaderText(null);
		alert.setContentText(message);
		if (devoteeTable.getScene() != null) {
			alert.initOwner(devoteeTable.getScene().getWindow());
		}
		alert.showAndWait();
	}
}
