-- 原型图 / 设计稿版本，以及项目与平台共用的素材库。
-- FEATURE 默认顺序插入 原型图、设计稿；已有设计文档的需求不会被这条迁移改写正文。

create table if not exists requirement_artifact (
    id uuid primary key,
    requirement_id uuid not null references requirement (id),
    artifact_key varchar(32) not null,
    version_no integer not null,
    title varchar(256),
    body text not null,
    content_type varchar(64) not null default 'text/html',
    current_flag boolean not null default false,
    source varchar(32) not null default 'MODEL',
    notice text,
    confirmed_at timestamptz,
    confirmed_by varchar(64),
    created_by varchar(64) not null,
    created_at timestamptz not null default now(),
    constraint requirement_artifact_key_ck check (artifact_key in ('PROTOTYPE', 'VISUAL_DESIGN')),
    constraint requirement_artifact_source_ck check (source in ('MODEL', 'FALLBACK', 'USER_EDIT', 'REVISE', 'ASSET')),
    unique (requirement_id, artifact_key, version_no)
);

create index if not exists idx_requirement_artifact_requirement
    on requirement_artifact (requirement_id, artifact_key, version_no);

create unique index if not exists uk_requirement_artifact_current
    on requirement_artifact (requirement_id, artifact_key)
    where current_flag;

create table if not exists requirement_artifact_message (
    id uuid primary key,
    requirement_id uuid not null references requirement (id),
    artifact_key varchar(32) not null,
    version_no integer,
    role varchar(16) not null,
    body text not null,
    created_by varchar(64),
    created_at timestamptz not null default now(),
    constraint requirement_artifact_message_role_ck check (role in ('user', 'system'))
);

create index if not exists idx_requirement_artifact_message
    on requirement_artifact_message (requirement_id, artifact_key, created_at);

create table if not exists asset_library_item (
    id uuid primary key,
    tenant_id varchar(64),
    project_id uuid references project (id) on delete cascade,
    kind varchar(32) not null,
    name varchar(128) not null,
    description text,
    mime_type varchar(128),
    content text,
    binary_content bytea,
    sort_no integer not null default 0,
    enabled boolean not null default true,
    created_by varchar(64),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint asset_library_kind_ck check (kind in ('ICON', 'IMAGE', 'MARK', 'COMPONENT', 'COLOR', 'ILLUSTRATION'))
);

create index if not exists idx_asset_library_scope
    on asset_library_item (tenant_id, project_id, kind, sort_no);

-- 把仍使用旧默认顺序的 FEATURE 场景升级到：需求说明 → 原型图 → 设计稿 → 设计文档 → …
update project_scene
   set artifact_keys = '["REQUIREMENT","PROTOTYPE","VISUAL_DESIGN","DESIGN","CODING_PR","TEST","ACCEPTANCE","RELEASE"]',
       updated_at = now()
 where scene_key = 'FEATURE'
   and artifact_keys in (
        '["REQUIREMENT","DESIGN","CODING_PR","TEST","ACCEPTANCE","RELEASE"]',
        '["REQUIREMENT", "DESIGN", "CODING_PR", "TEST", "ACCEPTANCE", "RELEASE"]'
   );

-- 平台默认素材（项目为空）。演示项目打开素材库时即可看到。
insert into asset_library_item (id, tenant_id, project_id, kind, name, description, mime_type, content, sort_no, enabled, created_by)
values
('00000000-0000-4000-8000-000000000101', null, null, 'ICON', '输入', '数字或文本输入图标', 'image/svg+xml',
 '<svg viewBox="0 0 24 24" fill="none" stroke="#007AFF" stroke-width="1.8" stroke-linecap="round"><rect x="3" y="7" width="18" height="10" rx="3"/><path d="M7 12h6"/><path d="M14 10v4"/></svg>',
 10, true, 'system'),
('00000000-0000-4000-8000-000000000102', null, null, 'ICON', '清除', '清除或关闭图标', 'image/svg+xml',
 '<svg viewBox="0 0 24 24" fill="none" stroke="#007AFF" stroke-width="1.8" stroke-linecap="round"><circle cx="12" cy="12" r="8"/><path d="m9 9 6 6M15 9l-6 6"/></svg>',
 20, true, 'system'),
('00000000-0000-4000-8000-000000000103', null, null, 'ICON', '表格', '表格图标', 'image/svg+xml',
 '<svg viewBox="0 0 24 24" fill="none" stroke="#007AFF" stroke-width="1.8"><rect x="4" y="5" width="16" height="14" rx="2"/><path d="M4 10h16M4 15h16M10 5v14M15 5v14"/></svg>',
 30, true, 'system'),
('00000000-0000-4000-8000-000000000111', null, null, 'MARK', '产品标识', 'ForgePilot 标识', 'image/svg+xml',
 '<svg viewBox="0 0 28 28" xmlns="http://www.w3.org/2000/svg"><rect width="28" height="28" rx="8" fill="#007AFF"/><text x="14" y="19" text-anchor="middle" font-size="11" font-weight="700" fill="#fff" font-family="sans-serif">FP</text></svg>',
 40, true, 'system'),
('00000000-0000-4000-8000-000000000121', null, null, 'COLOR', '白', '页面与卡片背景 #FFFFFF', 'text/plain', '#FFFFFF', 50, true, 'system'),
('00000000-0000-4000-8000-000000000122', null, null, 'COLOR', '品牌蓝', '主操作与强调色 #007AFF', 'text/plain', '#007AFF', 60, true, 'system'),
('00000000-0000-4000-8000-000000000131', null, null, 'ILLUSTRATION', '乘法表示意', '简易乘法表示意插图', 'image/svg+xml',
 '<svg viewBox="0 0 160 90" xmlns="http://www.w3.org/2000/svg"><rect width="160" height="90" rx="8" fill="#F5F5F7"/><rect width="160" height="22" rx="8" fill="#007AFF"/><text x="12" y="16" font-size="11" fill="#fff" font-family="sans-serif">× 1 2 3</text><text x="12" y="44" font-size="11" fill="#1D1D1F" font-family="sans-serif">1  1 2 3</text><text x="12" y="64" font-size="11" fill="#1D1D1F" font-family="sans-serif">2  2 4 6</text><text x="12" y="84" font-size="11" fill="#0071E3" font-family="sans-serif">3  3 6 9</text></svg>',
 70, true, 'system'),
('00000000-0000-4000-8000-000000000132', null, null, 'ILLUSTRATION', '输入练习', '输入数字出表的示意', 'image/svg+xml',
 '<svg viewBox="0 0 160 90" xmlns="http://www.w3.org/2000/svg"><rect width="160" height="90" rx="8" fill="#E8F1FF"/><text x="80" y="52" text-anchor="middle" font-size="28" font-weight="700" fill="#007AFF" font-family="sans-serif">9×9</text></svg>',
 80, true, 'system'),
('00000000-0000-4000-8000-000000000141', null, null, 'COMPONENT', '主键按钮', '主操作按钮样式', 'text/html',
 '<button type="button" class="btn-primary" style="height:36px;padding:0 16px;border:0;border-radius:8px;background:#007AFF;color:#fff;font-weight:650;cursor:pointer;">确认</button>',
 90, true, 'system'),
('00000000-0000-4000-8000-000000000142', null, null, 'COMPONENT', '输入框', '标题下的数字输入框', 'text/html',
 '<input type="number" class="fp-input" style="height:36px;padding:0 12px;border:1px solid #D2D2D7;border-radius:8px;background:#fff;color:#1D1D1F;" placeholder="输入数字，按回车出表" />',
 100, true, 'system'),
('00000000-0000-4000-8000-000000000143', null, null, 'COMPONENT', '乘法表样式', '品牌蓝表头的行列乘法表', 'text/html',
 '<table class="mul" style="border-collapse:separate;border-spacing:0;border:1px solid #D2D2D7;border-radius:10px;overflow:hidden;background:#fff;"><thead><tr><th style="background:#0071E3;color:#fff;width:42px;height:34px;">×</th><th style="background:#007AFF;color:#fff;width:42px;">1</th></tr></thead><tbody><tr><th style="background:#007AFF;color:#fff;">1</th><td style="text-align:center;background:rgba(0,122,255,0.10);color:#0071E3;font-weight:650;">1</td></tr></tbody></table>',
 110, true, 'system')
on conflict (id) do nothing;
