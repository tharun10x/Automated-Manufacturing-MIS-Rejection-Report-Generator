-- Master data. Keep in sync with tools/generate_pms_data.py.

INSERT INTO department (code, name, type) VALUES
    ('FDY', 'Foundry',      'FOUNDRY'),
    ('MCS', 'Machine Shop', 'MACHINE_SHOP');

INSERT INTO product (part_no, name, material, unit_weight_kg, unit_cost) VALUES
    ('CB-1101', 'Brake Drum',          'Grey CI', 18.500, 2100.00),
    ('CB-1102', 'Brake Disc',          'Grey CI',  9.200, 1350.00),
    ('CB-1103', 'Wheel Hub',           'SG Iron',  7.800, 1600.00),
    ('CB-1104', 'Steering Knuckle',    'SG Iron',  6.400, 1850.00),
    ('CB-1105', 'Differential Case',   'SG Iron', 11.000, 2400.00),
    ('CB-1106', 'Flywheel',            'Grey CI', 14.200, 1900.00),
    ('CB-1107', 'Bearing Cap',         'SG Iron',  2.100,  420.00),
    ('CB-1108', 'Mounting Bracket',    'SG Iron',  3.500,  560.00),
    ('CB-1109', 'Carrier Housing',     'SG Iron', 12.600, 2650.00),
    ('CB-1110', 'Exhaust Manifold',    'SG Iron',  8.900, 2200.00);

INSERT INTO machine (code, name, department_id) VALUES
    ('CNC-01', 'CNC Turning Centre 1',  (SELECT id FROM department WHERE code = 'MCS')),
    ('CNC-02', 'CNC Turning Centre 2',  (SELECT id FROM department WHERE code = 'MCS')),
    ('CNC-03', 'CNC Turning Centre 3',  (SELECT id FROM department WHERE code = 'MCS')),
    ('VMC-01', 'Vertical Machining 1',  (SELECT id FROM department WHERE code = 'MCS')),
    ('VMC-02', 'Vertical Machining 2',  (SELECT id FROM department WHERE code = 'MCS')),
    ('HMC-01', 'Horizontal Machining 1',(SELECT id FROM department WHERE code = 'MCS'));

INSERT INTO defect_code (code, description, category, department_type) VALUES
    ('BH', 'Blowholes',              'Gas',      'FOUNDRY'),
    ('PO', 'Porosity',               'Gas',      'FOUNDRY'),
    ('SH', 'Shrinkage',              'Metal',    'FOUNDRY'),
    ('CR', 'Cracks',                 'Metal',    'FOUNDRY'),
    ('SI', 'Sand inclusion',         'Sand',     'FOUNDRY'),
    ('MR', 'Misrun',                 'Pouring',  'FOUNDRY'),
    ('CS', 'Cold shut',              'Pouring',  'FOUNDRY'),
    ('DD', 'Dimensional deviation',  'Dimension','MACHINE_SHOP'),
    ('TH', 'Thread damage',          'Dimension','MACHINE_SHOP'),
    ('SF', 'Poor surface finish',    'Finish',   'MACHINE_SHOP'),
    ('TM', 'Tool marks',             'Finish',   'MACHINE_SHOP'),
    ('CD', 'Casting defect exposed', 'Casting',  'MACHINE_SHOP');
