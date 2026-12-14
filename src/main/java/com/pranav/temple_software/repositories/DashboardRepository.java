package com.pranav.temple_software.repositories;

import com.pranav.temple_software.models.DashboardStats;
import com.pranav.temple_software.models.PoojaDevoteeDetail;
import com.pranav.temple_software.utils.DatabaseManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class DashboardRepository {
	private static final Logger logger = LoggerFactory.getLogger(DashboardRepository.class);
	private Connection getConnection() throws SQLException {
		return DatabaseManager.getConnection();
	}

	public List<DashboardStats> getSevaStatistics(LocalDate fromDate, LocalDate toDate, String paymentMethod, String specificSevaId) {
		List<DashboardStats> stats = new ArrayList<>();
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT ri.seva_name, SUM(ri.quantity) as total_count, ");
		sql.append("SUM(CASE WHEN r.payment_mode = 'Cash' THEN ri.quantity ELSE 0 END) as cash_count, ");
		sql.append("SUM(CASE WHEN r.payment_mode = 'Online' THEN ri.quantity ELSE 0 END) as online_count, ");
		sql.append("SUM(ri.quantity * ri.price_at_sale) as total_amount ");
		sql.append("FROM Receipts r JOIN Receipt_Items ri ON r.receipt_id = ri.receipt_id ");
		sql.append("LEFT JOIN Sevas s ON ri.seva_name = s.seva_name ");
		sql.append("WHERE 1=1 ");

		// Exclude items that are listed as Vishesha Poojas
		sql.append("AND ri.seva_name NOT IN (SELECT vishesha_pooje_name FROM VisheshaPooje) ");
		List<Object> parameters = new ArrayList<>();
		if (fromDate != null) {
			sql.append("AND r.seva_date >= ? ");
			parameters.add(Date.valueOf(fromDate));
		}
		if (toDate != null) {
			sql.append("AND r.seva_date <= ? ");
			parameters.add(Date.valueOf(toDate));
		}
		if (paymentMethod != null && !paymentMethod.equals("All")) {
			sql.append("AND r.payment_mode = ? ");
			parameters.add(paymentMethod);
		}
		if (specificSevaId != null && !specificSevaId.isEmpty()) {
			sql.append("AND s.seva_id = ? ");
			parameters.add(specificSevaId);
		}

		sql.append("GROUP BY ri.seva_name ");
		sql.append("ORDER BY total_count DESC");
		try (Connection conn = getConnection();
		     PreparedStatement pstmt = conn.prepareStatement(sql.toString())) {

			for (int i = 0; i < parameters.size(); i++) {
				pstmt.setObject(i + 1, parameters.get(i));
			}

			ResultSet rs = pstmt.executeQuery();
			while (rs.next()) {
				stats.add(new DashboardStats(
						null,
						rs.getString("seva_name"),
						"SEVA",
						rs.getInt("total_count"),
						rs.getInt("cash_count"),
						rs.getInt("online_count"),
						rs.getDouble("total_amount")
				));
			}
		} catch (SQLException e) {
			logger.error("Error fetching seva statistics", e);
		}
		return stats;
	}


	public List<DashboardStats> getDonationStatistics(LocalDate fromDate, LocalDate toDate, String paymentMethod, String specificDonationId) {
		List<DashboardStats> stats = new ArrayList<>();
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT d.donation_id, d.donation_name, ");
		sql.append("COUNT(*) as total_count, ");
		sql.append("SUM(CASE WHEN dr.payment_mode = 'Cash' THEN 1 ELSE 0 END) as cash_count, ");
		sql.append("SUM(CASE WHEN dr.payment_mode = 'Online' THEN 1 ELSE 0 END) as online_count, ");
		sql.append("SUM(dr.donation_amount) as total_amount ");
		sql.append("FROM DonationReceipts dr ");
		sql.append("JOIN Donations d ON dr.donation_name = d.donation_name ");
		sql.append("WHERE 1=1 ");

		List<Object> parameters = new ArrayList<>();
		if (fromDate != null) {
			sql.append("AND dr.seva_date >= ? ");
			parameters.add(Date.valueOf(fromDate));
		}
		if (toDate != null) {
			sql.append("AND dr.seva_date <= ? ");
			parameters.add(Date.valueOf(toDate));
		}
		if (paymentMethod != null && !paymentMethod.equals("All")) {
			sql.append("AND dr.payment_mode = ? ");
			parameters.add(paymentMethod);
		}
		if (specificDonationId != null && !specificDonationId.isEmpty()) {
			sql.append("AND d.donation_id = ? ");
			parameters.add(specificDonationId);
		}

		sql.append("GROUP BY d.donation_id, d.donation_name ");
		sql.append("ORDER BY total_count DESC");

		try (Connection conn = getConnection();
		     PreparedStatement pstmt = conn.prepareStatement(sql.toString())) {
			for (int i = 0; i < parameters.size(); i++) {
				pstmt.setObject(i + 1, parameters.get(i));
			}
			ResultSet rs = pstmt.executeQuery();
			while (rs.next()) {
				stats.add(new DashboardStats(
						rs.getString("donation_id"),
						rs.getString("donation_name"),
						"DONATION",
						rs.getInt("total_count"),
						rs.getInt("cash_count"),
						rs.getInt("online_count"),
						rs.getDouble("total_amount")
				));
			}
		} catch (SQLException e) {
			logger.error("Error fetching donation statistics", e);
		}
		return stats;
	}

	public List<DashboardStats> getKaryakramaStatistics(LocalDate fromDate, LocalDate toDate, String paymentMethod, String specificKaryakramaId) {
		List<DashboardStats> stats = new ArrayList<>();
		StringBuilder sql = new StringBuilder();

		// MODIFIED SQL: Counts Receipts instead of Items
		sql.append("SELECT k.karyakrama_id, kr.karyakrama_name, ");
		sql.append("COUNT(kr.receipt_id) as total_count, "); // Count unique receipts
		sql.append("SUM(CASE WHEN kr.payment_mode = 'Cash' THEN 1 ELSE 0 END) as cash_count, "); // Count 1 for each cash receipt
		sql.append("SUM(CASE WHEN kr.payment_mode = 'Online' THEN 1 ELSE 0 END) as online_count, "); // Count 1 for each online receipt
		sql.append("SUM(kr.total_amount) as total_amount "); // Sum the total amount from the receipt header
		sql.append("FROM KaryakramaReceipts kr ");
		// Removed JOIN Karyakrama_Receipt_Items entirely
		sql.append("LEFT JOIN Karyakramagalu k ON kr.karyakrama_name = k.karyakrama_name ");
		sql.append("WHERE kr.karyakrama_name IS NOT NULL ");

		List<Object> parameters = new ArrayList<>();
		if (fromDate != null) {
			sql.append("AND kr.receipt_date >= ? ");
			parameters.add(Date.valueOf(fromDate));
		}
		if (toDate != null) {
			sql.append("AND kr.receipt_date <= ? ");
			parameters.add(Date.valueOf(toDate));
		}
		if (paymentMethod != null && !paymentMethod.equals("All")) {
			sql.append("AND kr.payment_mode = ? ");
			parameters.add(paymentMethod);
		}
		if (specificKaryakramaId != null && !specificKaryakramaId.isEmpty()) {
			sql.append("AND k.karyakrama_id = ? ");
			parameters.add(specificKaryakramaId);
		}

		sql.append("GROUP BY k.karyakrama_id, kr.karyakrama_name ORDER BY total_count DESC");

		try (Connection conn = getConnection();
		     PreparedStatement pstmt = conn.prepareStatement(sql.toString())) {
			for (int i = 0; i < parameters.size(); i++) {
				pstmt.setObject(i + 1, parameters.get(i));
			}
			ResultSet rs = pstmt.executeQuery();
			while (rs.next()) {
				stats.add(new DashboardStats(
						rs.getString("karyakrama_id"),
						rs.getString("karyakrama_name"),
						"KARYAKRAMA",
						rs.getInt("total_count"),
						rs.getInt("cash_count"),
						rs.getInt("online_count"),
						rs.getDouble("total_amount")
				));
			}
		} catch (SQLException e) {
			logger.error("Error fetching Karyakrama statistics", e);
		}
		return stats;
	}
	// COPY-PASTE THIS ENTIRE METHOD
	public List<DashboardStats> getShashwathaPoojaStatistics(LocalDate fromDate, LocalDate toDate) {
		List<DashboardStats> stats = new ArrayList<>();
		// *** MODIFIED SQL: Select and group by devotee_name ***
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT spr.devotee_name as item_name, "); // <-- **** THIS LINE WAS CHANGED ****
		sql.append("COUNT(spr.receipt_id) as total_count, ");
		sql.append("SUM(CASE WHEN spr.payment_mode = 'Cash' THEN 1 ELSE 0 END) as cash_count, ");
		sql.append("SUM(CASE WHEN spr.payment_mode = 'Online' THEN 1 ELSE 0 END) as online_count, ");
		sql.append("SUM(spr.amount) as total_amount ");
		sql.append("FROM ShashwathaPoojaReceipts spr ");
		sql.append("WHERE 1=1 ");

		List<Object> parameters = new ArrayList<>();
		if (fromDate != null) {
			sql.append("AND spr.receipt_date >= ? ");
			parameters.add(Date.valueOf(fromDate));
		}
		if (toDate != null) {
			sql.append("AND spr.receipt_date <= ? ");
			parameters.add(Date.valueOf(toDate));
		}
		// *** MODIFIED: Group by the devotee_name field ***
		sql.append("GROUP BY spr.devotee_name"); // <-- **** THIS LINE WAS CHANGED ****

		try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql.toString())) {
			for (int i = 0; i < parameters.size(); i++) {
				pstmt.setObject(i + 1, parameters.get(i));
			}
			ResultSet rs = pstmt.executeQuery();

			while (rs.next()) {
				int totalCount = rs.getInt("total_count");
				if (totalCount > 0) {
					stats.add(new DashboardStats(
							null, // No specific ID, grouping by name
							rs.getString("item_name"), // Get the name from the query
							"SHASHWATHA_POOJA",
							totalCount,
							rs.getInt("cash_count"),
							rs.getInt("online_count"),
							rs.getDouble("total_amount")
					));
				}
			}
		} catch (SQLException e) {
			logger.error("Error fetching Shashwatha Pooja statistics", e);
		}
		return stats;
	}

	public List<DashboardStats> getVisheshaPoojaStatistics(LocalDate fromDate, LocalDate toDate, String paymentMethod, String specificVisheshaPoojaId) {
		List<DashboardStats> stats = new ArrayList<>();
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT vp.vishesha_pooje_id, vp.vishesha_pooje_name, ");
		sql.append("SUM(ri.quantity) as total_count, ");
		sql.append("SUM(CASE WHEN r.payment_mode = 'Cash' THEN ri.quantity ELSE 0 END) as cash_count, ");
		sql.append("SUM(CASE WHEN r.payment_mode = 'Online' THEN ri.quantity ELSE 0 END) as online_count, ");
		sql.append("SUM(ri.quantity * ri.price_at_sale) as total_amount ");
		sql.append("FROM Receipts r JOIN Receipt_Items ri ON r.receipt_id = ri.receipt_id ");
		sql.append("JOIN VisheshaPooje vp ON ri.seva_name = vp.vishesha_pooje_name ");
		sql.append("WHERE 1=1 ");

		List<Object> parameters = new ArrayList<>();
		if (fromDate != null) {
			sql.append("AND r.seva_date >= ? ");
			parameters.add(Date.valueOf(fromDate));
		}
		if (toDate != null) {
			sql.append("AND r.seva_date <= ? ");
			parameters.add(Date.valueOf(toDate));
		}
		if (paymentMethod != null && !paymentMethod.equals("All")) {
			sql.append("AND r.payment_mode = ? ");
			parameters.add(paymentMethod);
		}
		if (specificVisheshaPoojaId != null && !specificVisheshaPoojaId.isEmpty()) {
			sql.append("AND vp.vishesha_pooje_id = ? ");
			parameters.add(specificVisheshaPoojaId);
		}

		sql.append("GROUP BY vp.vishesha_pooje_id, vp.vishesha_pooje_name ");
		sql.append("ORDER BY total_count DESC");

		try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql.toString())) {
			for (int i = 0; i < parameters.size(); i++) {
				pstmt.setObject(i + 1, parameters.get(i));
			}
			ResultSet rs = pstmt.executeQuery();
			while (rs.next()) {
				stats.add(new DashboardStats(
						rs.getString("vishesha_pooje_id"),
						rs.getString("vishesha_pooje_name"),
						"VISHESHA_POOJA",
						rs.getInt("total_count"),
						rs.getInt("cash_count"),
						rs.getInt("online_count"),
						rs.getDouble("total_amount")
				));
			}
		} catch (SQLException e) {
			logger.error("Error fetching Vishesha Pooja statistics", e);
		}
		return stats;
	}

	// ---- Devotee drill-down queries (Dashboard "View Devotees") ----
	// Each mirrors its statistics query above exactly (same joins, exclusions,
	// date column and filters), returning the individual devotee rows behind a
	// clicked Dashboard row. Invariant: SUM(quantity) = total_count and
	// SUM(poojaAmount) = total_amount of that Dashboard row.

	private static LocalDate toLocalDate(Date sqlDate) {
		return sqlDate == null ? null : sqlDate.toLocalDate();
	}

	public List<PoojaDevoteeDetail> getSevaDevoteeDetails(LocalDate fromDate, LocalDate toDate, String paymentMethod, String specificSevaId) {
		List<PoojaDevoteeDetail> details = new ArrayList<>();
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT r.receipt_id, r.devotee_name, r.rashi, r.nakshatra, r.seva_date, ");
		sql.append("ri.quantity, (ri.quantity * ri.price_at_sale) AS pooja_amount, r.total_amount, r.payment_mode ");
		sql.append("FROM Receipts r JOIN Receipt_Items ri ON r.receipt_id = ri.receipt_id ");
		sql.append("LEFT JOIN Sevas s ON ri.seva_name = s.seva_name ");
		sql.append("WHERE 1=1 ");
		sql.append("AND ri.seva_name NOT IN (SELECT vishesha_pooje_name FROM VisheshaPooje) ");

		List<Object> parameters = new ArrayList<>();
		if (fromDate != null) {
			sql.append("AND r.seva_date >= ? ");
			parameters.add(Date.valueOf(fromDate));
		}
		if (toDate != null) {
			sql.append("AND r.seva_date <= ? ");
			parameters.add(Date.valueOf(toDate));
		}
		if (paymentMethod != null && !paymentMethod.equals("All")) {
			sql.append("AND r.payment_mode = ? ");
			parameters.add(paymentMethod);
		}
		if (specificSevaId != null && !specificSevaId.isEmpty()) {
			sql.append("AND s.seva_id = ? ");
			parameters.add(specificSevaId);
		}
		sql.append("ORDER BY r.receipt_id");

		try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql.toString())) {
			for (int i = 0; i < parameters.size(); i++) {
				pstmt.setObject(i + 1, parameters.get(i));
			}
			ResultSet rs = pstmt.executeQuery();
			while (rs.next()) {
				details.add(new PoojaDevoteeDetail(
						rs.getInt("receipt_id"), rs.getString("devotee_name"), rs.getString("rashi"),
						rs.getString("nakshatra"), toLocalDate(rs.getDate("seva_date")), rs.getInt("quantity"),
						rs.getDouble("pooja_amount"), rs.getDouble("total_amount"), rs.getString("payment_mode")));
			}
		} catch (SQLException e) {
			logger.error("Error fetching seva devotee details", e);
		}
		return details;
	}

	public List<PoojaDevoteeDetail> getVisheshaPoojaDevoteeDetails(LocalDate fromDate, LocalDate toDate, String paymentMethod, String specificVisheshaPoojaId) {
		List<PoojaDevoteeDetail> details = new ArrayList<>();
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT r.receipt_id, r.devotee_name, r.rashi, r.nakshatra, r.seva_date, ");
		sql.append("ri.quantity, (ri.quantity * ri.price_at_sale) AS pooja_amount, r.total_amount, r.payment_mode ");
		sql.append("FROM Receipts r JOIN Receipt_Items ri ON r.receipt_id = ri.receipt_id ");
		sql.append("JOIN VisheshaPooje vp ON ri.seva_name = vp.vishesha_pooje_name ");
		sql.append("WHERE 1=1 ");

		List<Object> parameters = new ArrayList<>();
		if (fromDate != null) {
			sql.append("AND r.seva_date >= ? ");
			parameters.add(Date.valueOf(fromDate));
		}
		if (toDate != null) {
			sql.append("AND r.seva_date <= ? ");
			parameters.add(Date.valueOf(toDate));
		}
		if (paymentMethod != null && !paymentMethod.equals("All")) {
			sql.append("AND r.payment_mode = ? ");
			parameters.add(paymentMethod);
		}
		if (specificVisheshaPoojaId != null && !specificVisheshaPoojaId.isEmpty()) {
			sql.append("AND vp.vishesha_pooje_id = ? ");
			parameters.add(specificVisheshaPoojaId);
		}
		sql.append("ORDER BY r.receipt_id");

		try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql.toString())) {
			for (int i = 0; i < parameters.size(); i++) {
				pstmt.setObject(i + 1, parameters.get(i));
			}
			ResultSet rs = pstmt.executeQuery();
			while (rs.next()) {
				details.add(new PoojaDevoteeDetail(
						rs.getInt("receipt_id"), rs.getString("devotee_name"), rs.getString("rashi"),
						rs.getString("nakshatra"), toLocalDate(rs.getDate("seva_date")), rs.getInt("quantity"),
						rs.getDouble("pooja_amount"), rs.getDouble("total_amount"), rs.getString("payment_mode")));
			}
		} catch (SQLException e) {
			logger.error("Error fetching vishesha pooja devotee details", e);
		}
		return details;
	}

	public List<PoojaDevoteeDetail> getDonationDevoteeDetails(LocalDate fromDate, LocalDate toDate, String paymentMethod, String specificDonationId) {
		List<PoojaDevoteeDetail> details = new ArrayList<>();
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT dr.donation_receipt_id AS receipt_id, dr.devotee_name, dr.rashi, dr.nakshatra, dr.seva_date, ");
		sql.append("1 AS quantity, dr.donation_amount AS pooja_amount, dr.donation_amount AS receipt_total, dr.payment_mode ");
		sql.append("FROM DonationReceipts dr ");
		sql.append("JOIN Donations d ON dr.donation_name = d.donation_name ");
		sql.append("WHERE 1=1 ");

		List<Object> parameters = new ArrayList<>();
		if (fromDate != null) {
			sql.append("AND dr.seva_date >= ? ");
			parameters.add(Date.valueOf(fromDate));
		}
		if (toDate != null) {
			sql.append("AND dr.seva_date <= ? ");
			parameters.add(Date.valueOf(toDate));
		}
		if (paymentMethod != null && !paymentMethod.equals("All")) {
			sql.append("AND dr.payment_mode = ? ");
			parameters.add(paymentMethod);
		}
		if (specificDonationId != null && !specificDonationId.isEmpty()) {
			sql.append("AND d.donation_id = ? ");
			parameters.add(specificDonationId);
		}
		sql.append("ORDER BY dr.donation_receipt_id");

		try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql.toString())) {
			for (int i = 0; i < parameters.size(); i++) {
				pstmt.setObject(i + 1, parameters.get(i));
			}
			ResultSet rs = pstmt.executeQuery();
			while (rs.next()) {
				details.add(new PoojaDevoteeDetail(
						rs.getInt("receipt_id"), rs.getString("devotee_name"), rs.getString("rashi"),
						rs.getString("nakshatra"), toLocalDate(rs.getDate("seva_date")), rs.getInt("quantity"),
						rs.getDouble("pooja_amount"), rs.getDouble("receipt_total"), rs.getString("payment_mode")));
			}
		} catch (SQLException e) {
			logger.error("Error fetching donation devotee details", e);
		}
		return details;
	}

	public List<PoojaDevoteeDetail> getKaryakramaDevoteeDetails(LocalDate fromDate, LocalDate toDate, String paymentMethod, String specificKaryakramaId) {
		List<PoojaDevoteeDetail> details = new ArrayList<>();
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT kr.receipt_id, kr.devotee_name, kr.rashi, kr.nakshatra, kr.receipt_date, ");
		sql.append("1 AS quantity, kr.total_amount AS pooja_amount, kr.total_amount AS receipt_total, kr.payment_mode ");
		sql.append("FROM KaryakramaReceipts kr ");
		sql.append("LEFT JOIN Karyakramagalu k ON kr.karyakrama_name = k.karyakrama_name ");
		sql.append("WHERE kr.karyakrama_name IS NOT NULL ");

		List<Object> parameters = new ArrayList<>();
		if (fromDate != null) {
			sql.append("AND kr.receipt_date >= ? ");
			parameters.add(Date.valueOf(fromDate));
		}
		if (toDate != null) {
			sql.append("AND kr.receipt_date <= ? ");
			parameters.add(Date.valueOf(toDate));
		}
		if (paymentMethod != null && !paymentMethod.equals("All")) {
			sql.append("AND kr.payment_mode = ? ");
			parameters.add(paymentMethod);
		}
		if (specificKaryakramaId != null && !specificKaryakramaId.isEmpty()) {
			sql.append("AND k.karyakrama_id = ? ");
			parameters.add(specificKaryakramaId);
		}
		sql.append("ORDER BY kr.receipt_id");

		try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql.toString())) {
			for (int i = 0; i < parameters.size(); i++) {
				pstmt.setObject(i + 1, parameters.get(i));
			}
			ResultSet rs = pstmt.executeQuery();
			while (rs.next()) {
				details.add(new PoojaDevoteeDetail(
						rs.getInt("receipt_id"), rs.getString("devotee_name"), rs.getString("rashi"),
						rs.getString("nakshatra"), toLocalDate(rs.getDate("receipt_date")), rs.getInt("quantity"),
						rs.getDouble("pooja_amount"), rs.getDouble("receipt_total"), rs.getString("payment_mode")));
			}
		} catch (SQLException e) {
			logger.error("Error fetching karyakrama devotee details", e);
		}
		return details;
	}

	// NOTE: Shashwatha statistics group by devotee_name and ignore the payment-mode
	// filter (getShashwathaPoojaStatistics has no payment parameter). This mirrors
	// that exactly so detail sums reconcile with the clicked Dashboard row; the
	// clicked row's itemName is the devotee name for this type.
	public List<PoojaDevoteeDetail> getShashwathaPoojaDevoteeDetails(LocalDate fromDate, LocalDate toDate, String devoteeName) {
		List<PoojaDevoteeDetail> details = new ArrayList<>();
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT spr.receipt_id, spr.devotee_name, spr.rashi, spr.nakshatra, spr.receipt_date, ");
		sql.append("1 AS quantity, spr.amount AS pooja_amount, spr.amount AS receipt_total, spr.payment_mode ");
		sql.append("FROM ShashwathaPoojaReceipts spr ");
		sql.append("WHERE 1=1 ");

		List<Object> parameters = new ArrayList<>();
		if (fromDate != null) {
			sql.append("AND spr.receipt_date >= ? ");
			parameters.add(Date.valueOf(fromDate));
		}
		if (toDate != null) {
			sql.append("AND spr.receipt_date <= ? ");
			parameters.add(Date.valueOf(toDate));
		}
		if (devoteeName != null && !devoteeName.isEmpty()) {
			sql.append("AND spr.devotee_name = ? ");
			parameters.add(devoteeName);
		}
		sql.append("ORDER BY spr.receipt_id");

		try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql.toString())) {
			for (int i = 0; i < parameters.size(); i++) {
				pstmt.setObject(i + 1, parameters.get(i));
			}
			ResultSet rs = pstmt.executeQuery();
			while (rs.next()) {
				details.add(new PoojaDevoteeDetail(
						rs.getInt("receipt_id"), rs.getString("devotee_name"), rs.getString("rashi"),
						rs.getString("nakshatra"), toLocalDate(rs.getDate("receipt_date")), rs.getInt("quantity"),
						rs.getDouble("pooja_amount"), rs.getDouble("receipt_total"), rs.getString("payment_mode")));
			}
		} catch (SQLException e) {
			logger.error("Error fetching shashwatha pooja devotee details", e);
		}
		return details;
	}

	public List<String> getAllSevaNames() {
		List<String> sevaNames = new ArrayList<>();
		String sql = "SELECT seva_id, seva_name FROM Sevas ORDER BY display_order";
		try (Connection conn = getConnection(); Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
			while (rs.next()) {
				sevaNames.add(rs.getString("seva_id") + ":" + rs.getString("seva_name"));
			}
		} catch (SQLException e) {
			logger.error("Error fetching seva names", e);
		}
		return sevaNames;
	}

	public List<String> getAllDonationNames() {
		List<String> donationNames = new ArrayList<>();
		String sql = "SELECT donation_id, donation_name FROM Donations ORDER BY display_order";
		try (Connection conn = getConnection(); Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
			while (rs.next()) {
				donationNames.add(rs.getString("donation_id") + ":" + rs.getString("donation_name"));
			}
		} catch (SQLException e) {
			logger.error("Error fetching donation names", e);
		}
		return donationNames;
	}

	public List<String> getAllVisheshaPoojaNames() {
		List<String> names = new ArrayList<>();
		String sql = "SELECT vishesha_pooje_id, vishesha_pooje_name FROM VisheshaPooje ORDER BY display_order";
		try (Connection conn = getConnection(); Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
			while (rs.next()) {
				names.add(rs.getString("vishesha_pooje_id") + ":" + rs.getString("vishesha_pooje_name"));
			}
		} catch (SQLException e) {
			logger.error("Error fetching Vishesha Pooja names", e);
		}
		return names;
	}

	public List<String> getAllKaryakramaNames() {
		List<String> names = new ArrayList<>();
		String sql = "SELECT karyakrama_id, karyakrama_name FROM Karyakramagalu ORDER BY karyakrama_name";
		try (Connection conn = getConnection(); Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
			while (rs.next()) {
				names.add(rs.getString("karyakrama_id") + ":" + rs.getString("karyakrama_name"));
			}
		} catch (SQLException e) {
			logger.error("Error fetching Karyakrama names", e);
		}
		return names;
	}
}
