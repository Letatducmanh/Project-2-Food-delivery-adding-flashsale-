package vn.giaodoan.identity.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Vai trò (bảng {@code roles}, nạp sẵn ở V2). Chỉ đọc. */
@Entity
@Table(name = "roles")
public class Role {

    @Id
    private Short id;

    @Enumerated(EnumType.STRING)
    @Column(name = "code", nullable = false, length = 20)
    private RoleCode code;

    @Column(name = "name", nullable = false, length = 50)
    private String name;

    protected Role() {
    }

    public Short getId() {
        return id;
    }

    public RoleCode getCode() {
        return code;
    }

    public String getName() {
        return name;
    }
}
