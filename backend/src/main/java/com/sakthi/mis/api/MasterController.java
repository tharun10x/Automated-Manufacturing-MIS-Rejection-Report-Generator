package com.sakthi.mis.api;

import com.sakthi.mis.domain.DefectCode;
import com.sakthi.mis.domain.Department;
import com.sakthi.mis.domain.Machine;
import com.sakthi.mis.domain.Product;
import com.sakthi.mis.repo.DefectCodeRepository;
import com.sakthi.mis.repo.DepartmentRepository;
import com.sakthi.mis.repo.MachineRepository;
import com.sakthi.mis.repo.ProductRepository;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/masters")
public class MasterController {

    private final DepartmentRepository departments;
    private final ProductRepository products;
    private final MachineRepository machines;
    private final DefectCodeRepository defects;

    public MasterController(DepartmentRepository departments, ProductRepository products,
                            MachineRepository machines, DefectCodeRepository defects) {
        this.departments = departments;
        this.products = products;
        this.machines = machines;
        this.defects = defects;
    }

    @GetMapping("/departments")
    public List<Department> departments() { return departments.findAll(Sort.by("code")); }

    @GetMapping("/products")
    public List<Product> products() { return products.findAll(Sort.by("partNo")); }

    @GetMapping("/machines")
    public List<Machine> machines() { return machines.findAll(Sort.by("code")); }

    @GetMapping("/defects")
    public List<DefectCode> defects() { return defects.findAll(Sort.by("code")); }
}
