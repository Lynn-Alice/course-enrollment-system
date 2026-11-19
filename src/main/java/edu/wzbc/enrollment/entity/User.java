package edu.wzbc.enrollment.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("sys_user")
public class User {
    private Long id;
    private String studentNo;
    private String name;
    private String password;
    private Integer role;
    private Integer grade;
    private LocalDateTime createTime;
}
