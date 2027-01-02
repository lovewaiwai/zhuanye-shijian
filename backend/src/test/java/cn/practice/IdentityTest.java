package cn.practice;

import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties="ADMIN_PASSWORD=")
@ActiveProfiles("db")
@EnabledIfEnvironmentVariable(named="RUN_IDENTITY_DB_TESTS",matches="true")
@AutoConfigureMockMvc
@Transactional
class IdentityTest {
    @Autowired cn.practice.identity.service.Accounts accounts;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    private final String suffix=UUID.randomUUID().toString().substring(0,8);
    private final String password=UUID.randomUUID().toString();

    private JsonNode call(MockHttpSession session,String method,String uri,Object body,int expected) throws Exception {
        var request=request(org.springframework.http.HttpMethod.valueOf(method),"/api"+uri)
            .session(session).header("X-Teaching","1").contentType("application/json");
        if (body!=null) request.content(json.writeValueAsBytes(body));
        var response=mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    private MockHttpSession login(String code,String secret) throws Exception {
        return (MockHttpSession)mvc.perform(post("/api/sessions").header("X-Teaching","1")
            .contentType("application/json").content(json.writeValueAsBytes(Map.of("username",code,"password",secret))))
            .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
    }

    private MockHttpSession teacher(String code) throws Exception {
        call(new MockHttpSession(),"POST","/teachers",Map.of("username",code,"displayName","教师","password",password,"role","ADMIN"),200);
        var s=login(code,password);
        assertEquals("TEACHER",call(s,"GET","/users/me",null,200).get("role").asText());
        return s;
    }

    @Test
    void rosterAndAuthorization() throws Exception {
        var owner=teacher("t"+suffix);
        var other=teacher("b"+suffix);
        long teacherId=call(owner,"GET","/users/me",null,200).get("id").asLong();
        var form=Map.of("grade",2026,"name","一班","major","计算机","teacherId",teacherId);
        call(other,"POST","/classes",form,403);
        long id=call(owner,"POST","/classes",form,200).get("id").asLong();
        String path="/classes/"+id;
        call(other,"GET",path,null,403);
        var choices=call(other,"GET","/classes/options",null,200);
        var option=java.util.stream.StreamSupport.stream(choices.spliterator(),false)
            .filter(g->g.get("id").asLong()==id).findFirst().orElseThrow();
        assertEquals(Set.of("id","name","grade","major","teacherName"),json.convertValue(option,Map.class).keySet());
        call(new MockHttpSession(),"GET","/classes/options",null,401);
        call(owner,"GET","/users",null,403);
        db.update("INSERT INTO course(name,teacher_id) VALUES(?,?)","程序设计基础",teacherId);
        long course=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        db.update("INSERT INTO course_class(course_id,class_id) VALUES(?,?)",course,id);
        String scope=path+"/courses/"+course+"/access";
        call(new MockHttpSession(),"GET",scope,null,401);
        call(owner,"GET",scope,null,200);
        call(other,"GET",scope,null,403);
        var delegated=teacher("d"+suffix);
        long assigned=call(delegated,"GET","/users/me",null,200).get("id").asLong();
        db.update("INSERT INTO course(name,teacher_id) VALUES(?,?)","循环练习",assigned);
        long delegatedId=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        db.update("INSERT INTO course_class(course_id,class_id) VALUES(?,?)",delegatedId,id);
        call(owner,"GET",path+"/courses/"+delegatedId+"/access",null,403);
        call(delegated,"GET",path+"/courses/"+delegatedId+"/access",null,200);
        call(delegated,"GET",path,null,200);
        var row=Map.of("username","s"+suffix,"displayName","学生甲");
        var batch=Map.of("courseId",course,"students",List.of(row,row));
        String preview=path+"/imports/preview";
        call(other,"POST",preview,batch,403);
        var check=call(owner,"POST",preview,batch,200);
        assertEquals("待创建",check.get(0).get("status").asText());
        assertTrue(check.get(1).get("status").asText().contains("重复"));
        assertTrue(check.get(0).path("password").asText("").isEmpty());
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM app_user WHERE username=?",Integer.class,row.get("username")));
        assertTrue(call(owner,"GET",path,null,200).get("students").isEmpty());
        call(owner,"POST",preview,Map.of("courseId",course+1,"students",List.of(row)),403);
        var oversized=call(owner,"POST",preview,Map.of("courseId",course,"students",Collections.nCopies(201,row)),400);
        assertTrue(oversized.get("message").asText().contains("200"));
        var invalid=Map.of("courseId",course,"students",List.of(
            Map.of("username","!", "displayName","格式错误"),
            Map.of("username","t"+suffix, "displayName","教师"),
            Map.of("username","blank"+suffix,"displayName","")));
        var rejected=call(owner,"POST",preview,invalid,200);
        assertEquals(3,rejected.size());
        rejected.forEach(r->assertFalse(r.get("status").asText().startsWith("待")));
        call(other,"POST",path+"/imports",batch,403);
        var result=call(owner,"POST",path+"/imports",batch,200);
        assertTrue(result.get(0).get("password").isTextual());
        assertTrue(result.get(1).path("password").asText("").isEmpty());
        assertTrue(call(owner,"POST",path+"/imports",batch,200).get(0).path("password").asText("").isEmpty());
        var students=call(owner,"GET",path,null,200).get("students");
        assertEquals(1,students.size());
        String temp=result.get(0).get("password").asText();
        var student=login(row.get("username"),temp);
        call(student,"GET","/classes",null,403);
        call(student,"GET",scope,null,403);
        call(student,"PUT","/users/me",Map.of("displayName","未改密用户"),403);
        call(student,"PUT","/users/me/password",Map.of("oldPassword",temp,"password",password),200);
        student=login(row.get("username"),password);
        assertTrue(call(student,"GET",path,null,200).get("students").isEmpty());
        call(student,"POST",path+"/imports",batch,403);
        var identity=call(student,"GET",scope,null,200);
        assertEquals("STUDENT",identity.get("role").asText());
        assertEquals(course,identity.get("courseId").asLong());
        assertEquals(id,identity.get("classId").asLong());
        assertEquals(call(student,"GET","/users/me",null,200).get("id"),identity.get("userId"));
        assertFalse(identity.has("email"));
        call(delegated,"POST",path+"/imports/preview",batch,403);
        call(delegated,"POST",path+"/imports/preview",Map.of("courseId",delegatedId,"students",List.of(row)),200);
        call(delegated,"DELETE",path+"/students/"+identity.get("userId").asLong(),null,403);
        call(student,"POST",preview,batch,403);
        var second=call(owner,"POST","/classes",Map.of("grade",2026,"major","计算机","teacherId",teacherId,"name","二班"),200);
        String secondPath="/classes/"+second.get("id").asLong();
        call(student,"GET",secondPath,null,403);
        call(owner,"POST",secondPath+"/imports",batch,403);
        call(owner,"POST",secondPath+"/imports/preview",batch,403);
        String link=path+"/students/"+students.get(0).get("id").asLong();
        call(other,"DELETE",link,null,403);
        call(owner,"DELETE",link,null,200);
        call(student,"GET",path,null,403);
        call(student,"GET",scope,null,403);
        call(owner,"POST",path+"/students",row,200);
        assertEquals(1,call(student,"GET","/classes",null,200).size());
    }

    @Test
    void adminRevokesSessions() throws Exception {
        var code="admin"+suffix;
        mvc.perform(post("/api/teachers").contentType("application/json").content("{}"))
            .andExpect(status().isForbidden());
        var adminCode="a"+suffix;
        accounts.create(adminCode,"测试管理员","ADMIN",password,false);
        var admin=login(adminCode,password);
        var user=teacher(code);
        long uid=call(user,"GET","/users/me",null,200).get("id").asLong();
        var path="/users/"+uid;
        call(user,"GET","/users",null,403);
        call(admin,"PATCH",path,Map.of("enabled",false),200);
        call(user,"GET","/users/me",null,401);
        call(admin,"PATCH",path,Map.of("enabled",true),200);
        call(user,"GET","/users/me",null,401);
        var active=login(code,password);
        var temp=call(admin,"POST",path+"/resets",Map.of(),200).get("password").asText();
        call(active,"GET","/users/me",null,401);
        var reset=login(code,temp);
        call(reset,"GET","/classes",null,403);
        call(reset,"PUT","/users/me/password",Map.of("oldPassword",temp,"password",password),200);
        var fresh=login(code,password);
        assertFalse(call(fresh,"GET","/users/me",null,200).get("mustChange").asBoolean());
        call(fresh,"PUT","/users/me",Map.of("displayName","新名字","email","demo@example.com"),200);
        assertEquals("demo@example.com",call(fresh,"GET","/users/me",null,200).get("email").asText());
        call(fresh,"DELETE","/sessions/current",null,200);
    }

    @Test
    void registrationProfileAndClassLifecycle() throws Exception {
        var adminName="root"+suffix;
        accounts.create(adminName,"测试管理员","ADMIN",password,false);
        var admin=login(adminName,password);
        var teacherCode="q"+suffix;
        var teacher=teacher(teacherCode);
        var teacherId=call(teacher,"GET","/users/me",null,200).get("id").asLong();
        var duplicate=Map.of("username",teacherCode,"password",password,"displayName","同名账号");
        call(new MockHttpSession(),"POST","/teachers",duplicate,409);
        var group=Map.of("grade",2026,"major","计算机","name","专业实践二班","teacherId",teacherId);
        long classId=call(admin,"POST","/classes",group,200).get("id").asLong();
        String uri="/classes/"+classId;
        var info=call(teacher,"GET",uri,null,200);
        assertEquals(2026,info.get("grade").asInt());
        assertEquals(teacherId,info.get("teacherId").asLong());
        assertEquals("计算机",info.get("major").asText());
        assertEquals(0,info.get("studentCount").asInt());
        assertTrue(info.hasNonNull("createdAt"));
        call(admin,"POST","/users",Map.of("username","z"+suffix,"role","STUDENT","displayName","演示新生","password",password),200);
        var student=login("z"+suffix,password);
        var row=Map.of("username","z"+suffix);
        call(teacher,"POST",uri+"/students",row,200);
        call(teacher,"POST",uri+"/students",row,200);
        assertEquals(1,call(teacher,"GET",uri,null,200).get("studentCount").asInt());
        call(student,"GET",uri,null,403);
        call(student,"GET","/classes/teachers",null,403);
        call(student,"GET","/classes/options",null,403);
        call(teacher,"POST","/users",duplicate,403);
        call(admin,"POST","/classes",Map.of("teacherId",teacherId,"grade",0,"major","计算机","name","一班"),400);
        call(admin,"POST","/classes",Map.of("teacherId",teacherId,"grade",2026,"major","","name","一班"),400);
        call(teacher,"PUT","/users/me",Map.of("displayName","教师甲","email","bad-email"),400);
        call(teacher,"PUT","/users/me/password",Map.of("oldPassword","invalid","password",password),400);
        call(teacher,"GET","/users/me",null,200);
    }
}
