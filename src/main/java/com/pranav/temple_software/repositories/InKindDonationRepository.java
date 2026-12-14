package com.pranav.temple_software.repositories;

import com.pranav.temple_software.models.HistoryFilterCriteria;
import com.pranav.temple_software.models.InKindDonation;
import com.pranav.temple_software.utils.DatabaseManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class InKindDonationRepository {
	private static final Logger logger = LoggerFactory.getLogger(InKindDonationRepository.class);

	private Connection getConnection() throws SQLException {
		return DatabaseManager.getConnection();
	}

	public int getNextPredictedReceiptNumber() {
		String query = "SELECT COALESCE(MAX(in_kind_receipt_id), 0) + 1 AS next_id FROM InKindDonations";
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

	public int saveInKindDonation(InKindDonation donation) {
		synchronized (DatabaseManager.RECEIPT_SAVE_LOCK) {
			return saveInKindDonationTx(donation);
		}
	}

	private int saveInKindDonationTx(InKindDonation donation) {
		String sql = "INSERT INTO InKindDonations (in_kind_receipt_id, devotee_name, phone_number, address, pan_number, rashi, nakshatra, donation_date, item_description) " +
				"VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
		Connection conn = null;
		int receiptNumber = -1;
		try {
			conn = getConnection();
			conn.setAutoCommit(false);
			receiptNumber = allocateNextReceiptNumber(conn, "InKindDonations", "in_kind_receipt_id");
			logger.info("In-Kind Donation receipt number {} allocated (MAX+1, serialized by RECEIPT_SAVE_LOCK); saving for devotee '{}'",
					receiptNumber, donation.getDevoteeName());
			try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
				pstmt.setInt(1, receiptNumber);
				pstmt.setString(2, donation.getDevoteeName());
				pstmt.setString(3, donation.getPhoneNumber());
				pstmt.setString(4, donation.getAddress());
				pstmt.setString(5, donation.getPanNumber());
				pstmt.setString(6, donation.getRashi());
				pstmt.setString(7, donation.getNakshatra());
				pstmt.setDate(8, Date.valueOf(donation.getDonationDate()));
				pstmt.setString(9, donation.getItemDescription());

				int affectedRows = pstmt.executeUpdate();
				if (affectedRows > 0) {
					conn.commit();
					logger.info("In-Kind Donation receipt {} committed successfully", receiptNumber);
					return receiptNumber;
				}
				conn.rollback();
				logger.warn("In-Kind Donation insert for receipt number {} affected 0 rows; rolled back, number {} NOT consumed and will be reused by the next successful save",
						receiptNumber, receiptNumber);
				return -1;
			}
		} catch (SQLException e) {
			if (conn != null) {
				try { conn.rollback(); } catch (SQLException ex) { /* Original failure is logged below */ }
			}
			if (receiptNumber > 0) {
				logger.error("In-Kind Donation save FAILED (number {} had been allocated); transaction rolled back, number {} NOT consumed and will be reused by the next successful save. Devotee '{}'. Reason: {}",
						receiptNumber, receiptNumber, donation.getDevoteeName(), e.getMessage(), e);
			} else {
				logger.error("In-Kind Donation save FAILED before a receipt number was allocated; no number consumed. Devotee '{}'. Reason: {}",
						donation.getDevoteeName(), e.getMessage(), e);
			}
			return -1;
		} finally {
			if (conn != null) {
				try { conn.setAutoCommit(true); } catch (SQLException e) { /* Pool reset will handle on close */ }
				try { conn.close(); } catch (SQLException e) { /* Nothing useful left to do */ }
			}
		}
	}

	public List<InKindDonation> getFilteredInKindDonations(HistoryFilterCriteria criteria) {
		List<InKindDonation> donations = new ArrayList<>();
		List<Object> parameters = new ArrayList<>();

		StringBuilder sql = new StringBuilder("SELECT * FROM InKindDonations WHERE 1=1 ");

		if (criteria.getDevoteeName() != null) {
			sql.append("AND devotee_name LIKE ? ");
			parameters.add("%" + criteria.getDevoteeName() + "%");
		}
		if (criteria.getPhoneNumber() != null) {
			sql.append("AND phone_number LIKE ? ");
			parameters.add("%" + criteria.getPhoneNumber() + "%");
		}
		if (criteria.getReceiptId() != null) {
			sql.append("AND in_kind_receipt_id = ? ");
			try {
				parameters.add(Integer.parseInt(criteria.getReceiptId()));
			} catch (NumberFormatException e) {
				parameters.add(0);
			}
		}
		if (criteria.getFromDate() != null) {
			sql.append("AND donation_date >= ? ");
			parameters.add(java.sql.Date.valueOf(criteria.getFromDate()));
		}
		if (criteria.getToDate() != null) {
			sql.append("AND donation_date <= ? ");
			parameters.add(java.sql.Date.valueOf(criteria.getToDate()));
		}

		sql.append("ORDER BY in_kind_receipt_id DESC");

		try (Connection conn = getConnection();
		     PreparedStatement pstmt = conn.prepareStatement(sql.toString())) {

			for (int i = 0; i < parameters.size(); i++) {
				pstmt.setObject(i + 1, parameters.get(i));
			}

			try (ResultSet rs = pstmt.executeQuery()) {
				while (rs.next()) {
					donations.add(new InKindDonation(
							rs.getInt("in_kind_receipt_id"),
							rs.getString("devotee_name"),
							rs.getString("phone_number"),
							rs.getString("address"),
							rs.getString("pan_number"),
							rs.getString("rashi"),
							rs.getString("nakshatra"),
							rs.getDate("donation_date").toLocalDate(),
							rs.getString("item_description")
					));
				}
			}
		} catch (SQLException e) {
			logger.error("Error fetching filtered in-kind donations", e);
		}
		return donations;
	}
}