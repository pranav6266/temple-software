package com.pranav.temple_software.repositories;

import com.pranav.temple_software.models.HistoryFilterCriteria;
import com.pranav.temple_software.models.SevaReceiptData;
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

public class SevaReceiptRepository {
	private static final Logger logger = LoggerFactory.getLogger(SevaReceiptRepository.class);
	private static Connection getConnection() throws SQLException {
		return DatabaseManager.getConnection();
	}

	public int getNextPredictedReceiptNumber() {
		String query = "SELECT COALESCE(MAX(receipt_id), 0) + 1 AS next_id FROM Receipts";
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

	// Receipt numbers are allocated explicitly as MAX(id)+1 serialized by
	// DatabaseManager.RECEIPT_SAVE_LOCK held across allocation through commit inside the caller's transaction, NOT from the identity sequence.
	// A rolled-back or crashed save therefore consumes no number: the next save
	// recomputes the same MAX+1. (Identity allocation burns the value on rollback.)
	private static int allocateNextReceiptNumber(Connection conn, String table, String column) throws SQLException {
		// No LOCK TABLE: H2 2.x removed that syntax. Callers serialize the whole
		// save (allocation through commit) on DatabaseManager.RECEIPT_SAVE_LOCK.
		try (Statement stmt = conn.createStatement();
		     ResultSet rs = stmt.executeQuery("SELECT COALESCE(MAX(" + column + "), 0) + 1 FROM " + table)) {
			rs.next();
			return rs.getInt(1);
		}
	}

	public int saveReceipt(Connection conn, String name, String phone, String address, String panNumber, String rashi, String nakshatra, LocalDate date,
	                       double total, String paymentMode) throws SQLException {
		// Serialize allocation+header insert. The caller holds the same lock across
		// items+commit as well (reentrant for this thread); see ReceiptServices.
		synchronized (DatabaseManager.RECEIPT_SAVE_LOCK) {
			return saveReceiptTx(conn, name, phone, address, panNumber, rashi, nakshatra, date, total, paymentMode);
		}
	}

	private int saveReceiptTx(Connection conn, String name, String phone, String address, String panNumber, String rashi, String nakshatra, LocalDate date,
	                       double total, String paymentMode) throws SQLException {
		int receiptNumber = allocateNextReceiptNumber(conn, "Receipts", "receipt_id");
		logger.info("Seva receipt number {} allocated (MAX+1, serialized by RECEIPT_SAVE_LOCK); inserting header for devotee '{}', amount {}, mode {}",
				receiptNumber, name, total, paymentMode);
		String sql = "INSERT INTO Receipts (receipt_id, devotee_name, phone_number, address, pan_number, rashi, nakshatra, " +
				"seva_date, total_amount, payment_mode) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

		try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
			pstmt.setInt(1, receiptNumber);
			pstmt.setString(2, name);
			pstmt.setString(3, phone);
			pstmt.setString(4, address);
			pstmt.setString(5, panNumber);
			pstmt.setString(6, rashi);
			pstmt.setString(7, nakshatra);
			pstmt.setDate(8, Date.valueOf(date));
			pstmt.setDouble(9, total);
			pstmt.setString(10, paymentMode);

			int affectedRows = pstmt.executeUpdate();
			if (affectedRows > 0) {
				return receiptNumber;
			}
			logger.warn("Seva header insert for receipt number {} affected 0 rows; caller will roll back, number {} NOT consumed",
					receiptNumber, receiptNumber);
			return -1;
		}
	}

	public boolean saveReceiptItems(Connection conn, int receiptId, List<SevaEntry> sevas) throws SQLException {
		String sql = "INSERT INTO Receipt_Items (receipt_id, seva_name, quantity, price_at_sale) VALUES (?, ?, ?, ?)";
		try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
			for (SevaEntry seva : sevas) {
				pstmt.setInt(1, receiptId);
				pstmt.setString(2, seva.getName());
				pstmt.setInt(3, seva.getQuantity());
				pstmt.setDouble(4, seva.getAmount());
				pstmt.addBatch();
			}
			pstmt.executeBatch();
			return true;
		}
	}

	public List<SevaReceiptData> getFilteredReceipts(HistoryFilterCriteria criteria) {
		List<SevaReceiptData> receipts = new ArrayList<>();
		List<Object> parameters = new ArrayList<>();
		StringBuilder sql = new StringBuilder("SELECT * FROM receipts WHERE 1=1 ");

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
			sql.append("AND seva_date >= ? ");
			parameters.add(java.sql.Date.valueOf(criteria.getFromDate()));
		}
		if (criteria.getToDate() != null) {
			sql.append("AND seva_date <= ? ");
			parameters.add(java.sql.Date.valueOf(criteria.getToDate()));
		}
		if (criteria.getPaymentMode() != null && !criteria.getPaymentMode().equals("All")) {
			sql.append("AND payment_mode = ? ");
			parameters.add(criteria.getPaymentMode());
		}

		sql.append("ORDER BY receipt_id DESC");
		try (Connection conn = getConnection();
		     PreparedStatement stmt = conn.prepareStatement(sql.toString())) {

			for (int i = 0; i < parameters.size(); i++) {
				stmt.setObject(i + 1, parameters.get(i));
			}

			try (ResultSet rs = stmt.executeQuery()) {
				while (rs.next()) {
					int receiptId = rs.getInt("receipt_id");
					String devoteeName = rs.getString("devotee_name");
					String phoneNumber = rs.getString("phone_number");
					String address = rs.getString("address");
					String panNumber = rs.getString("pan_number");
					LocalDate sevaDate = rs.getDate("seva_date").toLocalDate();
					double totalAmount = rs.getDouble("total_amount");
					String rashi = rs.getString("rashi");
					String nakshatra = rs.getString("nakshatra");

					ObservableList<SevaEntry> sevas = getSevasForReceipt(conn, receiptId);
					String paymentMode = rs.getString("payment_mode");
					SevaReceiptData receipt = new SevaReceiptData(
							receiptId, devoteeName, phoneNumber, address, panNumber, rashi, nakshatra,
							sevaDate, sevas, totalAmount, paymentMode
					);
					receipts.add(receipt);
				}
			}
			logger.info("✅ Loaded {} filtered receipts from database.", receipts.size());
		} catch (SQLException e) {
			logger.error("❌ SQL error while fetching filtered receipts", e);
		}
		return receipts;
	}

	private ObservableList<SevaEntry> getSevasForReceipt(Connection conn, int receiptId) throws SQLException {
		ObservableList<SevaEntry> sevas = FXCollections.observableArrayList();
		String sql = "SELECT seva_name, quantity, price_at_sale FROM Receipt_Items WHERE receipt_id = ?";
		try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
			pstmt.setInt(1, receiptId);
			ResultSet rs = pstmt.executeQuery();
			while(rs.next()) {
				String name = rs.getString("seva_name");
				int quantity = rs.getInt("quantity");
				double price = rs.getDouble("price_at_sale");
				SevaEntry entry = new SevaEntry(name, price);
				entry.setQuantity(quantity);
				sevas.add(entry);
			}
		}
		return sevas;
	}
}