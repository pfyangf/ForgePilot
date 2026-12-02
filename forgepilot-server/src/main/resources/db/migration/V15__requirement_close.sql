-- 关闭需求：用「已关闭」替代「已取消」，并记下关闭前状态，便于重新打开。
-- 已发布的需求不能通过关闭撤回发布。已有「已取消」行迁到「已关闭」。

alter table requirement drop constraint if exists requirement_status_ck;

update requirement set status = '已关闭' where status = '已取消';

alter table requirement add constraint requirement_status_ck check (status in (
    '待分析', '待需求评审', '设计中', '待设计评审', '待开发',
    '开发中', '测试中', '待验收', '已完成', '已关闭', '已发布'
));

alter table requirement add column if not exists closed_from_status varchar(32);
alter table requirement add column if not exists closed_reason text;
alter table requirement add column if not exists closed_by uuid references sys_user (id);
alter table requirement add column if not exists closed_at timestamptz;
