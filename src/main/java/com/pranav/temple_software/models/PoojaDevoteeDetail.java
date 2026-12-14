package com.pranav.temple_software.models;

import java.time.LocalDate;

/**
 * One devotee row in the Dashboard drill-down (View Devotees) pane.
 * poojaAmount is the amount for the clicked item only (e.g. quantity x price
 * for a Seva line item), while receiptTotal is the grand total of the whole
 * receipt. Quantity meaning matches the Dashboard statistics: summed line
 * quantity for Seva/Vishesha Pooja, 1 per receipt for Donation/Karyakrama/
 * Shashwatha - so detail sums reconcile with the clicked Dashboard row.
 */
public class PoojaDevoteeDetail {
	private final int receiptId;
	private final String devoteeName;
	private final String rashi;
	private final String nakshatra;
	private final LocalDate date;
	private final int quantity;
	private final double poojaAmount;
	private final double receiptTotal;
	private final String paymentMode;

	public PoojaDevoteeDetail(int receiptId, String devoteeName, String rashi, String nakshatra,
	                          LocalDate date, int quantity, double poojaAmount, double receiptTotal,
	                          String paymentMode) {
		this.receiptId = receiptId;
		this.devoteeName = devoteeName;
		this.rashi = rashi;
		this.nakshatra = nakshatra;
		this.date = date;
		this.quantity = quantity;
		this.poojaAmount = poojaAmount;
		this.receiptTotal = receiptTotal;
		this.paymentMode = paymentMode;
	}

	public int getReceiptId() { return receiptId; }
	public String getDevoteeName() { return devoteeName; }
	public String getRashi() { return rashi; }
	public String getNakshatra() { return nakshatra; }
	public LocalDate getDate() { return date; }
	public int getQuantity() { return quantity; }
	public double getPoojaAmount() { return poojaAmount; }
	public double getReceiptTotal() { return receiptTotal; }
	public String getPaymentMode() { return paymentMode; }
}
