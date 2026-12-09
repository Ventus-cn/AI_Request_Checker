package com.example.ambiguity.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SensitiveDataMaskerTest {
  @Test
  void masksPhoneAndEmail() {
    SensitiveDataMasker.Result result = SensitiveDataMasker.mask(
        "联系人手机号 13800138000，邮箱 zhangsan@example.com，请通知本人。");
    assertEquals("联系人手机号 138****8000，邮箱 z***@example.com，请通知本人。", result.text());
    assertEquals(2, result.count());
  }

  @Test
  void masksIdCardAndBankCard() {
    SensitiveDataMasker.Result result = SensitiveDataMasker.mask(
        "身份证 110101199003071234，银行卡 6222020200001234567。");
    assertTrue(result.text().contains("110101********1234"));
    assertTrue(result.text().contains("6222****4567"));
    assertEquals(2, result.count());
  }

  @Test
  void masksApiKeyAndBearerToken() {
    SensitiveDataMasker.Result result = SensitiveDataMasker.mask(
        "key=sk-abcdefghijklmnop1234 header=Bearer abcdefgh12345678");
    assertEquals("key=sk-****1234 header=Bearer ****", result.text());
    assertEquals(2, result.count());
  }

  @Test
  void keepsOrdinaryTextUnchanged() {
    SensitiveDataMasker.Result result = SensitiveDataMasker.mask("系统应支持 10MB 文件上传，3 秒内返回结果。");
    assertEquals("系统应支持 10MB 文件上传，3 秒内返回结果。", result.text());
    assertEquals(0, result.count());
  }

  @Test
  void handlesNullAndEmpty() {
    assertEquals("", SensitiveDataMasker.mask(null).text());
    assertEquals("", SensitiveDataMasker.mask("").text());
    assertEquals(0, SensitiveDataMasker.mask("").count());
  }
}
