# -*- coding: utf-8 -*-
"""生成 JMeter 四场景 .jmx(JMeter5 要求每个元素后跟 hashTree 子树)"""
import io

ASSERT_JS = "if (prev.getResponseCode() != \"200\" || prev.getResponseDataAsString().contains('CODE500')) { AssertionResult.setFailure(true); AssertionResult.setFailureMessage('http-err-or-code500') }".replace("CODE500", chr(34)+"code"+chr(34)+":500")

def elem(xml, children=""):
    return xml + "<hashTree>" + children + "</hashTree>"


def sampler(name, method, path, body=None):
    arg = ""
    if body is not None:
        arg = ('<elementProp name="" elementType="HTTPArgument"><boolProp name="AlwaysEncoded">false</boolProp>'
               f'<stringProp name="Argument.value">{body}</stringProp><stringProp name="Argument.metadata">=</stringProp></elementProp>')
    return (f'<HTTPSamplerProxy guiclass="HttpTestSampleGui" testclass="HTTPSamplerProxy" testname="{name}">'
            '<stringProp name="HTTPSampler.domain">localhost</stringProp>'
            '<stringProp name="HTTPSampler.port">8080</stringProp>'
            '<stringProp name="HTTPSampler.protocol">http</stringProp>'
            f'<stringProp name="HTTPSampler.path">{path.replace(chr(38), chr(38)+"amp;")}</stringProp>'
            f'<stringProp name="HTTPSampler.method">{method}</stringProp>'
            '<boolProp name="HTTPSampler.postBodyRaw">true</boolProp>'
            '<boolProp name="HTTPSampler.followRedirects">true</boolProp>'
            '<boolProp name="HTTPSampler.use_keepalive">true</boolProp>'
            '<elementProp name="HTTPsampler.Arguments" elementType="Arguments" guiclass="HTTPArgumentsPanel" testclass="Arguments">'
            f'<collectionProp name="Arguments.arguments">{arg}</collectionProp></elementProp></HTTPSamplerProxy>')


def assertion():
    return ('<JSR223Assertion guiclass="TestBeanGUI" testclass="JSR223Assertion" testname="no500">'
            '<stringProp name="scriptLanguage">groovy</stringProp>'
            f'<stringProp name="script">{ASSERT_JS}</stringProp></JSR223Assertion>')


def headers(auth):
    return ('<HeaderManager guiclass="HeaderPanel" testclass="HeaderManager" testname="hdr"><collectionProp name="HeaderManager.headers">'
            '<elementProp name="" elementType="Header"><stringProp name="Header.name">Content-Type</stringProp><stringProp name="Header.value">application/json</stringProp></elementProp>'
            f'<elementProp name="" elementType="Header"><stringProp name="Header.name">Authorization</stringProp><stringProp name="Header.value">{auth}</stringProp></elementProp>'
            '</collectionProp></HeaderManager>')


def csv():
    return ('<CSVDataSet guiclass="TestBeanGUI" testclass="CSVDataSet" testname="tokens">'
            '<stringProp name="filename">../jmeter_data/tokens.txt</stringProp><stringProp name="variableNames">token</stringProp>'
            '<stringProp name="delimiter">,</stringProp><boolProp name="recycle">false</boolProp><boolProp name="stopThread">true</boolProp>'
            '<stringProp name="shareMode">shareMode.allThreads</stringProp></CSVDataSet>')


def threadgroup(name, threads, ramp):
    return (f'<ThreadGroup guiclass="ThreadGroupGui" testclass="ThreadGroup" testname="{name}">'
            f'<stringProp name="ThreadGroup.num_threads">{threads}</stringProp><stringProp name="ThreadGroup.ramp_time">{ramp}</stringProp>'
            '<elementProp name="ThreadGroup.main_controller" elementType="LoopController" guiclass="LoopControlPanel" testclass="LoopController">'
            '<boolProp name="LoopController.continue_forever">false</boolProp><stringProp name="LoopController.loops">1</stringProp></elementProp>'
            '<boolProp name="ThreadGroup.scheduler">false</boolProp><boolProp name="ThreadGroup.on_sample_error">continue</boolProp></ThreadGroup>')


def plan(path, groups_xml):
    io.open(path, "w", encoding="utf-8").write(
        '<?xml version="1.0" encoding="UTF-8"?>'
        '<jmeterTestPlan version="1.2" properties="5.0" jmeter="5.6.3">'
        '<hashTree><TestPlan guiclass="TestPlanGui" testclass="TestPlan" testname="plan">'
        '<boolProp name="TestPlan.functional_mode">false</boolProp></TestPlan>'
        f'<hashTree>{groups_xml}</hashTree></hashTree></jmeterTestPlan>')


def book_body(sid, court=None):
    return '{"slotId":%d%s}' % (sid, (',"courtNo":%d' % court) if court else '')


tok = "${JWT_TOKEN}"

inner = elem(csv()) + elem(headers("Bearer ${token}")) + elem(sampler("book", "POST", "/bookings", book_body(1640)), elem(assertion()))
plan("a.jmx", elem(threadgroup("A-seckill", 300, 1), inner))

innerB = elem(headers("Bearer " + tok)) + elem(sampler("dup", "POST", "/bookings", book_body(1641)), elem(assertion()))
plan("b.jmx", elem(threadgroup("B-dup", 100, 1), innerB))

innerC = elem(csv()) + elem(headers("Bearer ${token}")) + elem(sampler("court", "POST", "/bookings", book_body(1642, 3)), elem(assertion()))
plan("c.jmx", elem(threadgroup("C-court", 100, 1), innerC))

g1 = elem(threadgroup("D-book", 210, 3), elem(csv()) + elem(headers("Bearer ${token}")) + elem(sampler("book", "POST", "/bookings", book_body(1643)), elem(assertion())))
g2 = elem(threadgroup("D-cal", 60, 3), elem(headers("Bearer " + tok)) + elem(sampler("cal", "GET", "/resources/group-week"), elem(assertion())))
g3 = elem(threadgroup("D-res", 30, 3), elem(headers("Bearer " + tok)) + elem(sampler("res", "GET", "/resources?page=1&size=12"), elem(assertion())))
plan("d.jmx", g1 + g2 + g3)
print("4 plans ok")
