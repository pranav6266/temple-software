package com.pranav.temple_software.repositories;

import com.pranav.temple_software.models.DonationReceiptData;
import com.pranav.temple_software.models.HistoryFilterCriteria;
import com.pranav.temple_software.utils.DatabaseManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class DonationReceiptRepository {
	private static final Logger logger = LoggerFactory.getLogger(DonationReceiptRepository.class);

	private static Connection getConnection() throws SQLException {
		return DatabaseManager.getConnection();
	}

	public List<DonationReceiptData> getFilteredDonationReceipts(HistoryFilterCriteria criteria) {
		List<DonationReceiptData> donationReceipts = new ArrayList<>();
		List<Object> parameters = new ArrayList<>();
		StringBuilder sql = new StringBuilder("SELECT * FROM DonationReceipts WHERE 1=1 ");

		if (criteria.getDevoteeName() != null) {
			sql.append("AND devotee_name LIKE ? ");
			parameters.add("%" + criteria.getDevoteeName() + "%");
		}
		if (criteria.getPhoneNumber() != null) {
			sql.append("AND phone_number LIKE ? ");
			parameters.add("%" + criteria.getPhoneNumber() + "%");
		}
		if (criteria.getReceiptId() != null) {
			sql.append("AND donation_receipt_id = ? ");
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

		sql.append("ORDER BY donation_receipt_id DESC");

		try (Connection conn = getConnection();
		     PreparedStatement pstmt = conn.prepareStatement(sql.toString())) {

			for (int i = 0; i < parameters.size(); i++) {
				pstmt.setObject(i + 1, parameters.get(i));
			}

			try (ResultSet rs = pstmt.executeQuery()) {
				while (rs.next()) {
					int donationReceiptId = rs.getInt("donation_receipt_id");
					String devoteeName = rs.getString("devotee_name");
					String phoneNumber = rs.getString("phone_number");
					String address = rs.getString("address");
					String panNumber = rs.getString("pan_number");
					String rashi = rs.getString("rashi");
					String nakshatra = rs.getString("nakshatra");
					LocalDate sevaDate = rs.getDate("seva_date").toLocalDate();
					String donationName = rs.getString("donation_name");
					double donationAmount = rs.getDouble("donation_amount");
					String paymentMode = rs.getString("payment_mode");
					DonationReceiptData donationReceipt = new DonationReceiptData(
							donationReceiptId, devoteeName, phoneNumber, address, panNumber, rashi, nakshatra,
							sevaDate, donationName, donationAmount, paymentMode
					);
					donationReceipts.add(donationReceipt);
				}
			}
			logger.info("✅ Loaded {} filtered donation receipts from database.", donationReceipts.size());
		} catch (SQLException e) {
			logger.error("❌ SQL error while fetching filtered donation receipts", e);
		}
		return donationReceipts;
	}

	public int getNextPredictedReceiptNumber() {
		String query = "SELECT COALESCE(MAX(donation_receipt_id), 0) + 1 AS next_id FROM DonationReceipts";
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
	// DatabaseManager.RECEIPT_SAVE_LOCK held across allocation through commit inside this save's own transaction, NOT from the identity
	// sequence, so a failed save consumes no number (see SevaReceiptRepository).
	private static int allocateNextReceiptNumber(Connection conn, String table, String column) throws SQLException {
		// No LOCK TABLE: H2 2.x removed that syntax. Callers serialize the whole
		// save (allocation through commit) on DatabaseManager.RECEIPT_SAVE_LOCK.
		try (Statement stmt = conn.createStatement();
		     ResultSet rs = stmt.executeQuery("SELECT COALESCE(MAX(" + column + "), 0) + 1 FROM " + table)) {
			rs.next();
			return rs.getInt(1);
		}
	}

	public int saveDonationReceipt(String name, String phone, String address, String panNumber,
	                               String rashi, String nakshatra, LocalDate date,
	                               String donationName, double amount, String paymentMode) {
		synchronized (DatabaseManager.RECEIPT_SAVE_LOCK) {
			return saveDonationReceiptTx(name, phone, address, panNumber, rashi, nakshatra, date, donationName, amount, paymentMode);
		}
	}

	private int saveDonationReceiptTx(String name, String phone, String address, String panNumber,
	                               String rashi, String nakshatra, LocalDate date,
	                               String donationName, double amount, String paymentMode) {
		String sql = "INSERT INTO DonationReceipts (donation_receipt_id, devotee_name, phone_number, " +
				"address, pan_number, rashi, nakshatra, seva_date, donation_name, donation_amount, payment_mode) " +
				"VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
		Connection conn = null;
		int receiptNumber = -1;
		try {
			conn = getConnection();
			conn.setAutoCommit(false);
			receiptNumber = allocateNextReceiptNumber(conn, "DonationReceipts", "donation_receipt_id");
			logger.info("Donation receipt number {} allocated (MAX+1, serialized by RECEIPT_SAVE_LOCK); saving for devotee '{}', donation '{}', amount {}, mode {}",
					receiptNumber, name, donationName, amount, paymentMode);
			try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
				pstmt.setInt(1, receiptNumber);
				pstmt.setString(2, name);
				pstmt.setString(3, phone);
				pstmt.setString(4, address);
				pstmt.setString(5, panNumber);
				pstmt.setString(6, rashi);
				pstmt.setString(7, nakshatra);
				pstmt.setDate(8, java.sql.Date.valueOf(date));
				pstmt.setString(9, donationName);
				pstmt.setDouble(10, amount);
				pstmt.setString(11, paymentMode);

				int affectedRows = pstmt.executeUpdate();
				if (affectedRows > 0) {
					conn.commit();
					logger.info("Donation receipt {} committed successfully", receiptNumber);
					return receiptNumber;
				}
				conn.rollback();
				logger.warn("Donation insert for receipt number {} affected 0 rows; rolled back, number {} NOT consumed and will be reused by the next successful save",
						receiptNumber, receiptNumber);
				return -1;
			}
		} catch (SQLException e) {
			if (conn != null) {
				try { conn.rollback(); } catch (SQLException ex) { /* Log rollback failure below via original */ }
			}
			if (receiptNumber > 0) {
				logger.error("Donation receipt save FAILED (number {} had been allocated); transaction rolled back, number {} NOT consumed and will be reused by the next successful save. Devotee '{}', donation '{}', amount {}, mode {}. Reason: {}",
						receiptNumber, receiptNumber, name, donationName, amount, paymentMode, e.getMessage(), e);
			} else {
				logger.error("Donation receipt save FAILED before a receipt number was allocated; no number consumed. Devotee '{}', donation '{}', amount {}, mode {}. Reason: {}",
						name, donationName, amount, paymentMode, e.getMessage(), e);
			}
			return -1;
		} finally {
			if (conn != null) {
				try { conn.setAutoCommit(true); } catch (SQLException e) { /* Pool reset will handle on close */ }
				try { conn.close(); } catch (SQLException e) { /* Nothing useful left to do */ }
			}
		}
	}
}