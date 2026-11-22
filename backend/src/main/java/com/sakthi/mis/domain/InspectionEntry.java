package com.sakthi.mis.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "inspection_entry")
public class InspectionEntry {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "entry_date")
    private LocalDate entryDate;
    private String shift;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "department_id")
    private Department department;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id")
    private Product product;
    private String stage;
    @Column(name = "work_order")
    private String workOrder;
    @Column(name = "inspected_qty")
    private int inspectedQty;
    @Column(name = "accepted_qty")
    private int acceptedQty;
    @Column(name = "rejected_qty")
    private int rejectedQty;
    @Column(name = "reworked_qty")
    private int reworkedQty;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "defect_code_id")
    private DefectCode defectCode;
    @Column(name = "rejected_weight_kg")
    private BigDecimal rejectedWeightKg;
    @Column(name = "rejection_cost")
    private BigDecimal rejectionCost;
    @Column(name = "import_id")
    private Long importId;

    public Long getId() { return id; }
    public LocalDate getEntryDate() { return entryDate; }
    public void setEntryDate(LocalDate entryDate) { this.entryDate = entryDate; }
    public String getShift() { return shift; }
    public void setShift(String shift) { this.shift = shift; }
    public Department getDepartment() { return department; }
    public void setDepartment(Department department) { this.department = department; }
    public Product getProduct() { return product; }
    public void setProduct(Product product) { this.product = product; }
    public String getStage() { return stage; }
    public void setStage(String stage) { this.stage = stage; }
    public String getWorkOrder() { return workOrder; }
    public void setWorkOrder(String workOrder) { this.workOrder = workOrder; }
    public int getInspectedQty() { return inspectedQty; }
    public void setInspectedQty(int inspectedQty) { this.inspectedQty = inspectedQty; }
    public int getAcceptedQty() { return acceptedQty; }
    public void setAcceptedQty(int acceptedQty) { this.acceptedQty = acceptedQty; }
    public int getRejectedQty() { return rejectedQty; }
    public void setRejectedQty(int rejectedQty) { this.rejectedQty = rejectedQty; }
    public int getReworkedQty() { return reworkedQty; }
    public void setReworkedQty(int reworkedQty) { this.reworkedQty = reworkedQty; }
    public DefectCode getDefectCode() { return defectCode; }
    public void setDefectCode(DefectCode defectCode) { this.defectCode = defectCode; }
    public BigDecimal getRejectedWeightKg() { return rejectedWeightKg; }
    public void setRejectedWeightKg(BigDecimal rejectedWeightKg) { this.rejectedWeightKg = rejectedWeightKg; }
    public BigDecimal getRejectionCost() { return rejectionCost; }
    public void setRejectionCost(BigDecimal rejectionCost) { this.rejectionCost = rejectionCost; }
    public Long getImportId() { return importId; }
    public void setImportId(Long importId) { this.importId = importId; }
}
