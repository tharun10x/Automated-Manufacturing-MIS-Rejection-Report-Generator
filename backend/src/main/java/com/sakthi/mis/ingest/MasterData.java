package com.sakthi.mis.ingest;

import com.sakthi.mis.domain.*;
import com.sakthi.mis.repo.*;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Snapshot of master tables keyed by business code, taken once per import. */
@Component
public class MasterData {

    private final DepartmentRepository departments;
    private final ProductRepository products;
    private final MachineRepository machines;
    private final DefectCodeRepository defects;

    public MasterData(DepartmentRepository departments, ProductRepository products,
                      MachineRepository machines, DefectCodeRepository defects) {
        this.departments = departments;
        this.products = products;
        this.machines = machines;
        this.defects = defects;
    }

    public Snapshot snapshot() {
        return new Snapshot(
                departments.findAll().stream().collect(Collectors.toMap(d -> d.getCode().toUpperCase(), Function.identity())),
                products.findAll().stream().collect(Collectors.toMap(p -> p.getPartNo().toUpperCase(), Function.identity())),
                machines.findAll().stream().collect(Collectors.toMap(m -> m.getCode().toUpperCase(), Function.identity())),
                defects.findAll().stream().collect(Collectors.toMap(d -> d.getCode().toUpperCase(), Function.identity())));
    }

    public record Snapshot(Map<String, Department> departments, Map<String, Product> products,
                           Map<String, Machine> machines, Map<String, DefectCode> defects) {}
}
