package com.pranav.temple_software.repositories;

import com.pranav.temple_software.models.HistoryFilterCriteria;
import com.pranav.temple_software.models.ShashwathaPoojaReceipt;
import com.pranav.temple_software.utils.DatabaseManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class ShashwathaPoojaRepository {
	private static final Logger logger = LoggerFactory.getLogger(ShashwathaPoojaRepository.class);
	private Connection getConnection() throws SQLException {
		return DatabaseManager.getConnection();
	}

	public int getNextPredictedReceiptNumber() {
		String query = "SELECT COALESCE(MAX(receipt_id), 0) + 1 AS next_id FROM ShashwathaPoojaReceipts";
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

	public int saveShashwathaPooja(ShashwathaPoojaReceipt receipt) {
		synchronized (DatabaseManager.RECEIPT_SAVE_LOCK) {
			return saveShashwathaPoojaTx(receipt);
		}
	}

	private int saveShashwathaPoojaTx(ShashwathaPoojaReceipt receipt) {
		String sql = "INSERT INTO ShashwathaPoojaReceipts (receipt_id, devotee_name, phone_number, address, pan_number, rashi, nakshatra, receipt_date, pooja_date, amount, payment_mode) " +
				"VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
		Connection conn = null;
		int receiptNumber = -1;
		try {
			conn = getConnection();
			conn.setAutoCommit(false);
			receiptNumber = allocateNextReceiptNumber(conn, "ShashwathaPoojaReceipts", "receipt_id");
			logger.info("Shashwatha Pooja receipt number {} allocated (MAX+1, serialized by RECEIPT_SAVE_LOCK); saving for devotee '{}', amount {}, mode {}",
					receiptNumber, receipt.getDevoteeName(), receipt.getAmount(), receipt.getPaymentMode());
			try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
				pstmt.setInt(1, receiptNumber);
				pstmt.setString(2, receipt.getDevoteeName());
				pstmt.setString(3, receipt.getPhoneNumber());
				pstmt.setString(4, receipt.getAddress());
				pstmt.setString(5, receipt.getPanNumber());
				pstmt.setString(6, receipt.getRashi());
				pstmt.setString(7, receipt.getNakshatra());
				pstmt.setDate(8, Date.valueOf(receipt.getReceiptDate()));
				pstmt.setString(9, receipt.getPoojaDate());
				pstmt.setDouble(10, receipt.getAmount());
				pstmt.setString(11, receipt.getPaymentMode());
				int affectedRows = pstmt.executeUpdate();
				if (affectedRows > 0) {
					conn.commit();
					logger.info("Shashwatha Pooja receipt {} committed successfully", receiptNumber);
					return receiptNumber;
				}
				conn.rollback();
				logger.warn("Shashwatha Pooja insert for receipt number {} affected 0 rows; rolled back, number {} NOT consumed and will be reused by the next successful save",
						receiptNumber, receiptNumber);
				return -1;
			}
		} catch (SQLException e) {
			if (conn != null) {
				try { conn.rollback(); } catch (SQLException ex) { /* Original failure is logged below */ }
			}
			if (receiptNumber > 0) {
				logger.error("Shashwatha Pooja save FAILED (number {} had been allocated); transaction rolled back, number {} NOT consumed and will be reused by the next successful save. Devotee '{}', amount {}, mode {}. Reason: {}",
						receiptNumber, receiptNumber, receipt.getDevoteeName(), receipt.getAmount(), receipt.getPaymentMode(), e.getMessage(), e);
			} else {
				logger.error("Shashwatha Pooja save FAILED before a receipt number was allocated; no number consumed. Devotee '{}', amount {}, mode {}. Reason: {}",
						receipt.getDevoteeName(), receipt.getAmount(), receipt.getPaymentMode(), e.getMessage(), e);
			}
			return -1;
		} finally {
			if (conn != null) {
				try { conn.setAutoCommit(true); } catch (SQLException e) { /* Pool reset will handle on close */ }
				try { conn.close(); } catch (SQLException e) { /* Nothing useful left to do */ }
			}
		}
	}

	public List<ShashwathaPoojaReceipt> getFilteredShashwathaPoojaReceipts(HistoryFilterCriteria criteria) {
		List<ShashwathaPoojaReceipt> receipts = new ArrayList<>();
		List<Object> parameters = new ArrayList<>();
		StringBuilder sql = new StringBuilder("SELECT * FROM ShashwathaPoojaReceipts WHERE 1=1 ");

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
					receipts.add(new ShashwathaPoojaReceipt(
							rs.getInt("receipt_id"),
							rs.getString("devotee_name"),
							rs.getString("phone_number"),
							rs.getString("address"),
							rs.getString("pan_number"),
							rs.getString("rashi"),
							rs.getString("nakshatra"),
							rs.getDate("receipt_date").toLocalDate(),
							rs.getString("pooja_date"),
							rs.getDouble("amount"),
							rs.getString("payment_mode")
					));
				}
			}
		} catch (SQLException e) {
			logger.error("Error fetching filtered Shashwatha Pooja receipts", e);
		}
		return receipts;
	}
}