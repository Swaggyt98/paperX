alter table papers
    add column page_count int null;

alter table paper_parse_tasks
    add column paragraph_count int null;
