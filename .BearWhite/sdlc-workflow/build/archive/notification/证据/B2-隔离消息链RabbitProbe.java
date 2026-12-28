
import com.rabbitmq.client.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

class BrokerProbe {
 public static void main(String[] args) throws Exception {
  var cf=new ConnectionFactory();
  cf.setHost("127.0.0.1"); cf.setPort(5672);
  String v=System.getenv("IT_MQ_VHOST");
  if (v==null||!v.startsWith("repair-notice-it-e2e-")) throw new IllegalArgumentException("test vhost only");
  cf.setVirtualHost(v);cf.setUsername(System.getenv("IT_MQ_USER"));cf.setPassword(System.getenv("IT_MQ_PASS"));
  cf.setConnectionTimeout(2500);cf.setAutomaticRecoveryEnabled(false);
  try(var c=cf.newConnection();var ch=c.createChannel()) {
   if ("deadCount".equals(args[0])) {
    System.out.println(ch.queueDeclarePassive("repair.notice.dead.v1").getMessageCount());return;
   }
   if (!"publish".equals(args[0])) throw new IllegalArgumentException("unsupported test");
   ch.confirmSelect();AtomicBoolean returned=new AtomicBoolean();
   ch.addReturnListener(message->returned.set(true));
   var props=new AMQP.BasicProperties.Builder().contentType("application/json").contentEncoding("UTF-8").deliveryMode(2)
        .headers(Map.of("notice-attempt",0)).build();
   ch.basicPublish("repair.notice.events.v1","notice.dispatch.assigned",true,props,args[1].getBytes(StandardCharsets.UTF_8));
   ch.waitForConfirmsOrDie(3000);Thread.sleep(100);
   if(returned.get()) throw new IllegalStateException("unroutable");
   System.out.println("CONFIRMED");
  }
 }
}
