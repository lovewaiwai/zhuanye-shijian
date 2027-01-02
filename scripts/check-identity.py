"""Run against local db and a running frontend after node scripts/class-demo.mjs."""
import argparse
import json
import os
import re
import secrets
from pathlib import Path

from playwright.sync_api import expect, sync_playwright

parser = argparse.ArgumentParser()
parser.add_argument("--port", type=int, default=5173)
parser.add_argument("--chrome", action="store_true")
parser.add_argument("--admin", action="store_true", help="验证本地 .env 的管理员建号和停用")
args=parser.parse_args()
root=Path(__file__).resolve().parents[1]
fixture=json.loads((root/".env.class-demo").read_text(encoding="utf8"))
prefix=fixture["prefix"]
base=f"http://localhost:{args.port}"
assert re.fullmatch("demo[a-f0-9]{10}",prefix)


def run(browser):
    page=browser.new_page(viewport={"width":1280,"height":850},locale="zh-CN")
    page.set_default_timeout(12000)
    errors=[]
    page.on("pageerror", lambda e:errors.append(str(e)))
    page.on("dialog",lambda dialog:dialog.accept())

    def click(text):
        page.get_by_role("button",name=text,exact=True).click()

    def fill(name,value):
        page.get_by_label(name,exact=True).fill(value)

    def login(username,password):
        fill("账号",username)
        fill("密码",password)
        click("登录")
        page.get_by_role("button",name="退出登录").wait_for()

    def logout():
        click("退出登录")
        page.locator("input[autocomplete=username]").wait_for()

    def denied(path):
        page.goto(base+path)
        page.wait_for_url(base+"/")
        page.locator("main [role=status]").wait_for()

    denied("/experiments")
    expect(page.locator("input[autocomplete=username]")).to_be_visible()
    login(prefix+"t",fixture["teacher"])
    denied("/student/experiments")
    page.get_by_role("button").filter(has_text=prefix).first.wait_for()
    finder=page.get_by_role("textbox",name="查找班级")
    finder.fill("no-class-"+prefix)
    expect(page.locator("main h3")).to_have_count(0)
    finder.fill("一班")
    page.locator("button").filter(has_text=prefix).first.click()
    page.get_by_text("学生名单",exact=True).wait_for()
    page.locator("summary").click()
    roster=page.locator("textarea")
    roster.fill(prefix+"01,演示甲"+chr(10)+prefix+"01,演示甲")
    click("预检名单")
    expect(page.locator("details tbody tr")).to_have_count(2)
    expect(page.locator("details button[type=button]")).to_be_disabled()
    expect(page.locator("code")).to_have_count(0)
    # Verify a new login in a separate browser context before leaving the teacher session.
    imported="trial"+secrets.token_hex(6)
    roster.fill(imported+",验收学生"+chr(10)+imported+",验收学生")
    expect(page.locator("details table")).to_have_count(0)
    click("预检名单")
    confirm=page.locator("details button[type=button]")
    expect(confirm).to_be_enabled()
    confirm.click()
    result=page.locator("code").filter(has_text=re.compile(".+")).first
    result.wait_for()
    temporary=result.inner_text().strip()
    assert len(temporary)>=8
    page.get_by_role("button",name=re.compile("清除结果|清空结果")).click()
    expect(page.locator("code")).to_have_count(0)
    child=browser.new_page(viewport={"width":390,"height":844})
    child.set_default_timeout(8500)
    child.goto(base+"/")
    child.locator("input[autocomplete=username]").fill(imported)
    child.locator("input[autocomplete=current-password]").fill(temporary)
    child.get_by_role("button",name="登录",exact=True).click()
    child.locator("input[autocomplete=new-password]").wait_for()
    child.goto(base+"/student/experiments")
    child.wait_for_url(base+"/")
    child.locator("input[autocomplete=current-password]").fill(temporary)
    secret=secrets.token_hex(16)
    child.locator("input[autocomplete=new-password]").fill(secret)
    child.locator("form button").first.click()
    child.locator("input[autocomplete=username]").fill(imported)
    child.locator("input[autocomplete=current-password]").fill(secret)
    child.get_by_role("button",name="登录",exact=True).click()
    child.locator("button").filter(has_text=prefix).first.wait_for()
    entry=page.locator("tbody tr").filter(has_text=imported)
    entry.get_by_role("button").click()
    expect(entry).to_have_count(0)
    child.reload()
    child.get_by_role("button",name="退出登录").wait_for()
    child.get_by_text(re.compile("暂无班级|还没有班级")).wait_for()
    expect(child.locator("button").filter(has_text=prefix)).to_have_count(0)
    child.close()
    print("PASS 新账号去重、首次改密、重新登录和移出班级后访问失效")
    click("返回列表")
    page.locator("button").filter(has_text=prefix).first.wait_for()
    finder.fill("二班")
    page.locator("button").filter(has_text=prefix).first.click()
    page.get_by_text("学生名单",exact=True).wait_for()
    page.get_by_placeholder(re.compile("已有学生")).fill(prefix+"01")
    click("添加学生")
    person=page.locator("tbody tr").filter(has_text=prefix+"01")
    person.wait_for()
    person.get_by_role("button").click()
    expect(person).to_have_count(0)
    logout()
    for number,secret,label in [("01","first","一班"),("02","second","二班")]:
        login(prefix+number,fixture[secret])
        denied("/experiments")
        page.set_viewport_size({"width":390,"height":844})
        tile=page.locator("button").filter(has_text=prefix)
        expect(tile).to_have_count(1)
        expect(tile).to_contain_text(label)
        tile.click()
        page.get_by_text("返回列表").wait_for()
        expect(page.locator("table")).to_have_count(0)
        assert page.evaluate("document.body.scrollWidth<=innerWidth")
        logout()
    print("PASS 直接访问、年级筛选、重复名单、学生添加与移出、跨班隔离和移动端")
    page.set_viewport_size({"width":1280,"height":850})

    code="accept"+secrets.token_hex(6)
    password=secrets.token_hex(16)
    new=secrets.token_hex(16)
    click("注册教师账号")
    fill("账号",code)
    fill("姓名","测试教师")
    fill("密码",password)
    click("注册")
    page.locator("input[autocomplete=current-password]").wait_for()
    login(code,password)
    click("创建班级")
    fill("专业","验收专业")
    fill("班级名称",code)
    click("保存班级")
    page.get_by_text("学生名单",exact=True).wait_for()
    click("返回列表")
    expect(page.locator("button").filter(has_text=code)).to_have_count(1)
    click("个人资料")
    fill("姓名","实践教师")
    fill("邮箱",code+"@example.com")
    click("保存资料")
    page.locator("main [role=status]").wait_for()
    page.reload()
    page.locator("h1").filter(has_text="实践教师").wait_for()
    click("个人资料")
    expect(page.locator("input[type=email]")).to_have_value(code+"@example.com")
    page.locator("input[autocomplete=current-password]").fill(password)
    page.locator("input[autocomplete=new-password]").fill(new)
    page.locator("input[autocomplete=new-password]").locator("xpath=ancestor::form").locator("button").click()
    page.locator("input[autocomplete=username]").wait_for()
    login(code,new)
    page.get_by_role("button",name="创建班级").wait_for()
    logout()
    print("PASS 教师注册、个人资料保存与刷新、个人改密、重新登录")

    if args.admin:
        admin_pass=os.environ.get("ADMIN_PASSWORD") or next((line.split("=",1)[1].strip() for line in (root/".env").read_text(encoding="utf-8-sig").splitlines() if line.startswith("ADMIN_PASSWORD=")),None)
        if not admin_pass: raise RuntimeError("请设置本机 ADMIN_PASSWORD 再运行管理员用例")
        login("admin",admin_pass)
        panel=page.locator("section").filter(has=page.get_by_text("账号管理",exact=True)).first
        panel.locator("form input").nth(0).fill(code+"s")
        panel.locator("form input").nth(1).fill("测试学生")
        panel.locator("input[type=password]").fill(password)
        panel.locator("form button").click()
        row=panel.locator("tr").filter(has_text=code+"s")
        row.wait_for()
        row.get_by_role("button",name="停用",exact=True).click()
        row.get_by_role("button",name="启用",exact=True).wait_for()
        logout()
        fill("账号",code+"s")
        fill("密码",password)
        with page.expect_response(lambda r:r.url.endswith("/api/sessions")) as outcome:
            click("登录")
        assert outcome.value.status==401
        print("PASS 管理员建号、停用及登录拒绝")
    assert not errors,errors


with sync_playwright() as playwright:
    browser=playwright.chromium.launch(channel="chrome" if args.chrome else None,headless=True)
    try:
        run(browser)
    finally:
        browser.close()
