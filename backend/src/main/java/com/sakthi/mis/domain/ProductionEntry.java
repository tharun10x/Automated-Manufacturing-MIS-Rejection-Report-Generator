package com.sakthi.mis.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "production_entry")
public class ProductionEntry {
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
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "machine_id")
    private Machine machine;
    @Column(name = "work_order")
    private String workOrder;
    @Column(name = "planned_qty")
    private int plannedQty;
    @Column(name = "produced_qty")
    private int producedQty;
    @Column(name = "poured_weight_kg")
    private BigDecimal pouredWeightKg;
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
    public Machine getMachine() { return machine; }
    public void setMachine(Machine machine) { this.machine = machine; }
    public String getWorkOrder() { return workOrder; }
    public void setWorkOrder(String workOrder) { this.workOrder = workOrder; }
    public int getPlannedQty() { return plannedQty; }
    public void setPlannedQty(int plannedQty) { this.plannedQty = plannedQty; }
    public int getProducedQty() { return producedQty; }
    public void setProducedQty(int producedQty) { this.producedQty = producedQty; }
    public BigDecimal getPouredWeightKg() { return pouredWeightKg; }
    public void setPouredWeightKg(BigDecimal pouredWeightKg) { this.pouredWeightKg = pouredWeightKg; }
    public Long getImportId() { return importId; }
    public void setImportId(Long importId) { this.importId = importId; }
}
