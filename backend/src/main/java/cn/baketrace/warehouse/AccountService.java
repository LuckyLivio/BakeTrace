package cn.baketrace.warehouse;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AccountService implements ApplicationRunner {
    private final AccountMapper accounts;
    private final InventoryMapper inventory;
    private final Environment environment;

    AccountService(AccountMapper accounts, InventoryMapper inventory, Environment environment) {
        this.accounts = accounts;
        this.inventory = inventory;
        this.environment = environment;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (inventory.lockInventory() == null) throw new IllegalStateException("库存守卫缺失");
        provision("warehouse", "仓库", "WAREHOUSE", null);
        provision("qc", "品控", "QUALITY", null);
        provision("east", "东店", "STORE", "东店");
        provision("west", "西店", "STORE", "西店");
    }

    private void provision(String name, String label, String role, String store) {
        if (accounts.find(name) != null) return;
        String password = environment.getProperty("BT_" + name.toUpperCase(java.util.Locale.ROOT) + "_PASSWORD");
        if (password == null || password.isBlank()) return;
        var salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        Long storeId = store == null ? null : accounts.store(store);
        accounts.add(new AccountMapper.Account(name, role, storeId, label,
                Base64.getEncoder().encodeToString(salt),
                Base64.getEncoder().encodeToString(derive(password, salt))));
    }

    SessionUser authenticate(String name, String password) {
        if (name == null || password == null || name.length() > 40 || password.length() > 512) return null;
        var row = accounts.find(name);
        byte[] salt = row == null ? new byte[16] : Base64.getDecoder().decode(row.salt());
        byte[] actual = derive(password, salt);
        if (row == null || !MessageDigest.isEqual(actual, Base64.getDecoder().decode(row.hash()))) return null;
        return new SessionUser(row.username(), row.role(), row.storeId(), row.displayName());
    }

    private static byte[] derive(String password, byte[] salt) {
        var spec = new PBEKeySpec(password.toCharArray(), salt, 210000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("密码校验算法不可用", error);
        } finally {
            spec.clearPassword();
        }
    }
}
