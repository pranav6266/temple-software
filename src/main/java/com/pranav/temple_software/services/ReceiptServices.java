package com.pranav.temple_software.services;

import com.pranav.temple_software.controllers.MainController;
import com.pranav.temple_software.models.SevaEntry;
import com.pranav.temple_software.models.SevaReceiptData;
import com.pranav.temple_software.utils.DatabaseManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import javafx.application.Platform;
import javafx.collections.FXCollections;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public class ReceiptServices {
	private static final Logger logger = LoggerFactory.getLogger(ReceiptServices.class);
	private final MainController controller;

	public ReceiptServices(MainController controller) {
		this.controller = controller;
	}

	public void handlePrintAllPending() {
		List<SevaEntry> pendingItems = controller.selectedSevas.stream()
				.filter(entry -> entry.getPrintStatus() == SevaEntry.PrintStatus.PENDING)
				.collect(Collectors.toList());

		if (pendingItems.isEmpty()) {
			controller.showAlert("No Pending Items", "All items have been processed.");
			return;
		}
		processSelectedItems(pendingItems);
	}

	public void handleRetryFailed() {
		List<SevaEntry> failedItems = controller.selectedSevas.stream()
				.filter(entry -> entry.getPrintStatus() == SevaEntry.PrintStatus.FAILED)
				.collect(Collectors.toList());

		if (failedItems.isEmpty()) {
			controller.showAlert("No Failed Items", "No failed items to retry.");
			return;
		}

		Platform.runLater(() -> {
			failedItems.forEach(entry -> entry.setPrintStatus(SevaEntry.PrintStatus.PENDING));
			controller.updatePrintStatusLabel();
		});
		processSelectedItems(failedItems);
	}

	public void handleClearSuccessful() {
		List<SevaEntry> successfulItems = controller.selectedSevas.stream()
				.filter(entry -> entry.getPrintStatus() == SevaEntry.PrintStatus.SUCCESS)
				.toList();

		if (successfulItems.isEmpty()) {
			controller.showAlert("No Successful Items", "No successful items to clear.");
			return;
		}

		Platform.runLater(() -> {
			controller.selectedSevas.removeAll(successfulItems);
			controller.updatePrintStatusLabel();

			if (controller.selectedSevas.isEmpty()) {
				controller.clearForm();
			}
		});
	}

	public void retryIndividualItem(SevaEntry item) {
		Platform.runLater(() -> item.setPrintStatus(SevaEntry.PrintStatus.PENDING));
		processSelectedItems(Collections.singletonList(item));
	}

	private void processSelectedItems(List<SevaEntry> itemsToProcess) {
		final String devoteeName = controller.devoteeNameField.getText();
		final String phoneNumber = controller.contactField.getText();
		final String address = controller.addressField.getText();
		final String panNumber = controller.panNumberField.getText();
		final LocalDate date = controller.sevaDatePicker.getValue();
		String rashiValue = controller.raashiComboBox.getValue();
		final String raashi = (rashiValue != null && rashiValue.equals("ಆಯ್ಕೆ")) ? "" : rashiValue;
		final String nakshatra = controller.nakshatraComboBox.getValue();

		if (date == null || (!controller.cashRadio.isSelected() && !controller.onlineRadio.isSelected())) {
			controller.showAlert("Validation Error", "Please ensure date and payment method are selected.");
			return;
		}
		String paymentMode = controller.cashRadio.isSelected() ? "Cash" : "Online";
		double sevaTotal = itemsToProcess.stream().mapToDouble(SevaEntry::getTotalAmount).sum();

		// Mark items as printing UI status
		itemsToProcess.forEach(item -> Platform.runLater(() -> item.setPrintStatus(SevaEntry.PrintStatus.PRINTING)));
		controller.updatePrintStatusLabel();

		// 1. Define Lazy Save Action
		Supplier<Integer> lazySaveAction = () -> {
			// Hold the save lock across allocation through commit so the explicit
			// MAX+1 number cannot race another save (the repository re-enters it).
			synchronized (DatabaseManager.RECEIPT_SAVE_LOCK) {
			int actualSavedId = -1;
			Connection conn = null;
			try {
				conn = DatabaseManager.getConnection();
				conn.setAutoCommit(false); // Start transaction

				actualSavedId = controller.sevaReceiptRepository.saveReceipt(
						conn, devoteeName, phoneNumber, address, panNumber, raashi, nakshatra,
						date, sevaTotal, paymentMode
				);

				if (actualSavedId != -1) {
					boolean itemsSaved = controller.sevaReceiptRepository.saveReceiptItems(conn, actualSavedId, itemsToProcess);
					if (itemsSaved) {
						conn.commit();
						logger.info("Seva receipt {} committed successfully (header + {} item(s), devotee '{}', amount {}, mode {})",
								actualSavedId, itemsToProcess.size(), devoteeName, sevaTotal, paymentMode);
						return actualSavedId; // SUCCESS
					} else {
						conn.rollback();
						logger.warn("Seva receipt {} rolled back because saving its items failed; number {} NOT consumed and will be reused by the next successful save. Devotee '{}', amount {}",
								actualSavedId, actualSavedId, devoteeName, sevaTotal);
						return -1; // Item save failed
					}
				} else {
					conn.rollback();
					logger.warn("Seva receipt header save failed (no number allocated); rolled back, no number consumed. Devotee '{}', amount {}",
							devoteeName, sevaTotal);
					return -1; // Receipt save failed
				}
			} catch (SQLException e) {
				if (conn != null) {
					try {
						conn.rollback();
					} catch (SQLException ex) { /* Original failure is logged below */ }
				}
				if (actualSavedId > 0) {
					logger.error("Seva receipt save FAILED after number {} was allocated; transaction rolled back, number {} NOT consumed and will be reused by the next successful save. Devotee '{}', amount {}, mode {}. Reason: {}",
							actualSavedId, actualSavedId, devoteeName, sevaTotal, paymentMode, e.getMessage(), e);
				} else {
					logger.error("Seva receipt save FAILED before a receipt number was allocated; transaction rolled back, no number consumed. Devotee '{}', amount {}, mode {}. Reason: {}",
							devoteeName, sevaTotal, paymentMode, e.getMessage(), e);
				}
				return -1;
			} finally {
				if (conn != null) {
					try {
						conn.close();
					} catch (SQLException e) { /* Log connection closing failure */ }
				}
			}
			}
		};

		// 2. Create Temp Data Object (Predicted ID for preview)
		int predictedReceiptNo = controller.sevaReceiptRepository.getNextPredictedReceiptNumber();
		SevaReceiptData tempData = new SevaReceiptData(
				predictedReceiptNo, devoteeName, phoneNumber, address, panNumber, raashi, nakshatra,
				date, FXCollections.observableArrayList(itemsToProcess), sevaTotal, paymentMode
		);

		// 3. Callback for Print Success/Failure (Update UI)
		Consumer<Boolean> afterPrintCallback = (printSuccess) -> {
			if (printSuccess) {
				markItemsAsSuccess(itemsToProcess);
			} else {
				markItemsAsFailed(itemsToProcess, "Print job was cancelled or failed");
			}
			controller.updatePrintStatusLabel();
		};

		// 4. Callback for Dialog Close (Cancel)
		Runnable onDialogClosed = () -> {
			boolean stillPrinting = itemsToProcess.stream()
					.anyMatch(entry -> entry.getPrintStatus() == SevaEntry.PrintStatus.PRINTING);
			if (stillPrinting) {
				markItemsAsFailed(itemsToProcess, "Print preview was cancelled");
			}
		};

		// 5. Open Preview with Lazy Save Action
		controller.receiptPrinter.showPrintPreview(tempData, controller.mainStage, afterPrintCallback, onDialogClosed, lazySaveAction);
	}

	private void markItemsAsFailed(List<SevaEntry> items, String reason) {
		Platform.runLater(() -> {
			items.forEach(entry -> entry.setPrintStatus(SevaEntry.PrintStatus.FAILED));
			controller.updatePrintStatusLabel();
		});
	}

	private void markItemsAsSuccess(List<SevaEntry> items) {
		Platform.runLater(() -> {
			items.forEach(entry -> entry.setPrintStatus(SevaEntry.PrintStatus.SUCCESS));
			controller.updatePrintStatusLabel();
		});
	}
}