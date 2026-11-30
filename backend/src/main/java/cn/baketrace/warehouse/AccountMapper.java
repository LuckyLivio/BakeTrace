package cn.baketrace.warehouse;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
interface AccountMapper {
    record Account(String username, String role, Long storeId, String displayName, String salt, String hash) {}

    @Select("SELECT username,role_name,store_id,display_name,salt,password_hash FROM app_account WHERE username=#{username}")
    Account find(String username);

    @Select("SELECT id FROM store WHERE name=#{name}")
    Long store(String name);

    @Insert("""
            INSERT INTO app_account(username,role_name,store_id,display_name,salt,password_hash)
            VALUES(#{username},#{role},#{storeId},#{displayName},#{salt},#{hash})
            """)
    int add(Account account);
}
