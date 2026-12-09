ALTER TABLE file_asset
    ADD COLUMN inline_content MEDIUMBLOB NULL COMMENT '小型采集截图的原始字节，其他文件仍按对象键存放';
