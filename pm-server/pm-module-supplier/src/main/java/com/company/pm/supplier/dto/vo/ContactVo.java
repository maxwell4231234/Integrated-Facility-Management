package com.company.pm.supplier.dto.vo;

import com.company.pm.supplier.entity.SupContact;
import lombok.Data;

import java.time.LocalDateTime;

/** 联系人行 */
@Data
public class ContactVo {

    private Long id;
    private Long supplierId;
    private String name;
    private String position;
    private String phone;
    private String email;
    private Integer isPrimary;
    private String remark;
    private LocalDateTime createdAt;

    public static ContactVo of(SupContact c) {
        ContactVo v = new ContactVo();
        v.id = c.getId();
        v.supplierId = c.getSupplierId();
        v.name = c.getName();
        v.position = c.getPosition();
        v.phone = c.getPhone();
        v.email = c.getEmail();
        v.isPrimary = c.getIsPrimary();
        v.remark = c.getRemark();
        v.createdAt = c.getCreatedAt();
        return v;
    }
}
