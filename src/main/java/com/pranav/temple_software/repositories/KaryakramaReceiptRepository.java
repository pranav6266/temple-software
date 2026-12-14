package com.pranav.temple_software.repositories;

import com.pranav.temple_software.models.HistoryFilterCriteria;
import com.pranav.temple_software.models.KaryakramaReceiptData;
import com.pranav.temple_software.models.SevaEntry;
import com.pranav.temple_software.utils.DatabaseManager;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class KaryakramaReceiptRepository {
	private static final Logger logger = LoggerFactory.getLogger(KaryakramaReceiptRepository.class);
	private Connection getConnection() throws SQLException {
		return DatabaseManager.getConnection();
	}

	public int getNextPredictedReceiptNumber() {
		String query = "SELECT COALESCE(MAX(receipt_id), 0) + 1 AS next_id FROM KaryakramaReceipts";
		try (Connection conn = getConnection();
		     Statement stmt = conn.createStatement();
		     ResultSet rs = stmt.executeQuery(query)) {
			if (rs.next()) {
				return rs.getInt("next_id");
			}
		} catch (SQLException e) {
			logger.error("Failed to fetch next predicted receipt number", e);
		}
		return 0;
	}

	// See SevaReceiptRepository.allocateNextReceiptNumber: explicit MAX+1 serialized
	// by DatabaseManager.RECEIPT_SAVE_LOCK inside the caller's transaction, so
	// rollbacks/crashes consume no receipt number.
	private static int allocateNextReceiptNumber(Connection conn, String table, String column) throws SQLException {
		// No LOCK TABLE: H2 2.x removed that syntax. Callers serialize the whole
		// save (allocation through commit) on DatabaseManager.RECEIPT_SAVE_LOCK.
		try (Statement stmt = conn.createStatement();
		     ResultSet rs = stmt.executeQuery("SELECT COALESCE(MAX(" + column + "), 0) + 1 FROM " + table)) {
			rs.next();
			return rs.getInt(1);
		}
	}

	public int saveReceipt(Connection conn, KaryakramaReceiptData data) throws SQLException {
		// Serialize allocation+header insert. The caller holds the same lock across
		// items+commit as well (reentrant for this thread); see KaryakramaController.
		synchronized (DatabaseManager.RECEIPT_SAVE_LOCK) {
			return saveReceiptTx(conn, data);
		}
	}

	private int saveReceiptTx(Connection conn, KaryakramaReceiptData data) throws SQLException {
		int receiptNumber = allocateNextReceiptNumber(conn, "KaryakramaReceipts", "receipt_id");
		logger.info("Karyakrama receipt number {} allocated (MAX+1, serialized by RECEIPT_SAVE_LOCK); inserting header for devotee '{}', karyakrama '{}', amount {}, mode {}",
				receiptNumber, data.getDevoteeName(), data.getKaryakramaName(), data.getTotalAmount(), data.getPaymentMode());
		String sql = "INSERT INTO KaryakramaReceipts (receipt_id, devotee_name, phone_number, address, pan_number, rashi, nakshatra, karyakrama_name, receipt_date, total_amount, payment_mode) " +
				"VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
		try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
			pstmt.setInt(1, receiptNumber);
			pstmt.setString(2, data.getDevoteeName());
			pstmt.setString(3, data.getPhoneNumber());
			pstmt.setString(4, data.getAddress());
			pstmt.setString(5, data.getPanNumber());
			pstmt.setString(6, data.getRashi());
			pstmt.setString(7, data.getNakshatra());
			pstmt.setString(8, data.getKaryakramaName());
			pstmt.setDate(9, Date.valueOf(data.getReceiptDate()));
			pstmt.setDouble(10, data.getTotalAmount());
			pstmt.setString(11, data.getPaymentMode());

			int affectedRows = pstmt.executeUpdate();
			if (affectedRows > 0) {
				return receiptNumber;
			}
			logger.warn("Karyakrama header insert for receipt number {} affected 0 rows; caller will roll back, number {} NOT consumed",
					receiptNumber, receiptNumber);
		}
		return -1;
	}

	public boolean saveReceiptItems(Connection conn, int receiptId, List<SevaEntry> items) throws SQLException {
		String sql = "INSERT INTO Karyakrama_Receipt_Items (receipt_id, item_name, quantity, price_at_sale) VALUES (?, ?, ?, ?)";
		try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
			for (SevaEntry item : items) {
				pstmt.setInt(1, receiptId);
				pstmt.setString(2, item.getName());
				pstmt.setInt(3, item.getQuantity());
				pstmt.setDouble(4, item.getAmount());
				pstmt.addBatch();
			}
			pstmt.executeBatch();
			return true;
		}
	}

	public List<KaryakramaReceiptData> getFilteredReceipts(HistoryFilterCriteria criteria) {
		List<KaryakramaReceiptData> receipts = new ArrayList<>();
		List<Object> parameters = new ArrayList<>();
		StringBuilder sql = new StringBuilder("SELECT * FROM KaryakramaReceipts WHERE 1=1 ");

		if (criteria.getDevoteeName() != null) {
			sql.append("AND devotee_name LIKE ? ");
			parameters.add("%" + criteria.getDevoteeName() + "%");
		}
		if (criteria.getPhoneNumber() != null) {
			sql.append("AND phone_number LIKE ? ");
			parameters.add("%" + criteria.getPhoneNumber() + "%");
		}
		if (criteria.getReceiptId() != null) {
			sql.append("AND receipt_id = ? ");
			try {
				parameters.add(Integer.parseInt(criteria.getReceiptId()));
			} catch (NumberFormatException e) {
				parameters.add(0);
			}
		}
		if (criteria.getFromDate() != null) {
			sql.append("AND receipt_date >= ? ");
			parameters.add(java.sql.Date.valueOf(criteria.getFromDate()));
		}
		if (criteria.getToDate() != null) {
			sql.append("AND receipt_date <= ? ");
			parameters.add(java.sql.Date.valueOf(criteria.getToDate()));
		}
		if (criteria.getPaymentMode() != null && !criteria.getPaymentMode().equals("All")) {
			sql.append("AND payment_mode = ? ");
			parameters.add(criteria.getPaymentMode());
		}

		sql.append("ORDER BY receipt_id DESC");

		try (Connection conn = getConnection();
		     PreparedStatement pstmt = conn.prepareStatement(sql.toString())) {

			for (int i = 0; i < parameters.size(); i++) {
				pstmt.setObject(i + 1, parameters.get(i));
			}

			try (ResultSet rs = pstmt.executeQuery()) {
				while (rs.next()) {
					int receiptId = rs.getInt("receipt_id");
					ObservableList<SevaEntry> items = getItemsForReceipt(conn, receiptId);
					receipts.add(new KaryakramaReceiptData(
							receiptId,
							rs.getString("devotee_name"),
							rs.getString("phone_number"),
							rs.getString("address"),
							rs.getString("pan_number"),
							rs.getString("rashi"),
							rs.getString("nakshatra"),
							rs.getString("karyakrama_name"),
							rs.getDate("receipt_date").toLocalDate(),
							items,
							rs.getDouble("total_amount"),
							rs.getString("payment_mode")
					));
				}
			}
		} catch (SQLException e) {
			logger.error("Error fetching all Karyakrama receipts", e);
		}
		return receipts;
	}

	private ObservableList<SevaEntry> getItemsForReceipt(Connection conn, int receiptId) throws SQLException {
		ObservableList<SevaEntry> items = FXCollections.observableArrayList();
		String sql = "SELECT item_name, quantity, price_at_sale FROM Karyakrama_Receipt_Items WHERE receipt_id = ?";
		try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
			pstmt.setInt(1, receiptId);
			ResultSet rs = pstmt.executeQuery();
			while (rs.next()) {
				String name = rs.getString("item_name");
				int quantity = rs.getInt("quantity");
				double price = rs.getDouble("price_at_sale");
				SevaEntry entry = new SevaEntry(name, price);
				entry.setQuantity(quantity);
				items.add(entry);
			}
		}
		return items;
	}
}