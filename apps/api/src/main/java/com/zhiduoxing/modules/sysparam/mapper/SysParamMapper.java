package com.zhiduoxing.modules.sysparam.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhiduoxing.modules.sysparam.entity.SysParam;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SysParamMapper extends BaseMapper<SysParam> {

    @Select("SELECT * FROM sys_param ORDER BY sort_order")
    List<SysParam> selectAllOrdered();

    /** 锁住全部参数行（共 5 行）：串行化并发保存，日志里的修改前值才准确。 */
    @Select("SELECT * FROM sys_param ORDER BY sort_order FOR UPDATE")
    List<SysParam> selectAllForUpdate();
}
